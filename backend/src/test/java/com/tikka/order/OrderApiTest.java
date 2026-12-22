package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.http.Cookie;

import org.awaitility.Awaitility;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;
import com.tikka.booking.BookingApiTest;

/**
 * Shared vocabulary for the order and payment tests. Everything goes through the public HTTP API;
 * SQL arranges data (see {@code TestFixtures}) and the only direct use of Redis is to empty it to
 * provoke a failure. The simulated gateway answers fast; subclasses that need other timings
 * declare their own {@code @SpringBootTest(properties = ...)}.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION })
abstract class OrderApiTest extends BookingApiTest {

	static final String WEBHOOK_SECRET = "test-webhook-secret";

	static final String SECRET_PROPERTY = "tikka.payment.webhook-secret=" + WEBHOOK_SECRET;

	static final String FAST_GATEWAY = "tikka.payment.gateway-delay=PT0.3S";

	static final String NO_RECONCILIATION = "tikka.reconciliation.interval=PT1H";

	/** The simulated gateway approves this card (and any other valid one that is not listed below). */
	static final String APPROVED_CARD = "4242424242424242";

	static final String DECLINED_CARD = "4000000000000002";

	/** The simulated gateway never answers this one. */
	static final String SILENT_CARD = "4000000000009999";

	static final Pattern TICKET_CODE = Pattern.compile("[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}");

	private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);

	private final AtomicInteger webhookCounter = new AtomicInteger();

	@Autowired
	private StringRedisTemplate redisForFailures;

	// ---------------------------------------------------------------- accounts

	/** Logs an existing buyer in again: a new session (Redis loses the old ones when it is emptied). */
	protected Buyer login(Buyer buyer) {
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(buyer.email(), PASSWORD);
		Cookie session = mvc.perform(withCsrf(mvc.post().uri("/api/auth/login"))
				.contentType(MediaType.APPLICATION_JSON).content(credentials)).getResponse().getCookie("SESSION");
		assertThat(session).as("session cookie after logging in again").isNotNull();
		return new Buyer(buyer.email(), session);
	}

	// ---------------------------------------------------------------- scenarios

	protected SeatedEvent seatedEventStartingAt(String name, Instant startsAt, int seatCount) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		long[] seats = fixtures.seats(zone, "A", seatCount);
		long event = fixtures.event(venue, name, "APPROVED", startsAt, Instant.now().minus(1, ChronoUnit.DAYS));
		fixtures.eventZone(event, zone, "50.00", seatCount);
		return new SeatedEvent(venue, event, zone, seats);
	}

	protected GeneralEvent generalEventStartingAt(String name, Instant startsAt, int capacity) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Floor", "GENERAL");
		long event = fixtures.event(venue, name, "APPROVED", startsAt, Instant.now().minus(1, ChronoUnit.DAYS));
		fixtures.eventZone(event, zone, "30.00", capacity);
		return new GeneralEvent(venue, event, zone, capacity);
	}

	// ---------------------------------------------------------------- paying

	protected static String cardBody(String cardNumber) {
		return "{\"cardNumber\": \"%s\"}".formatted(cardNumber);
	}

	protected MockMvcRequestBuilder payRequest(Buyer buyer, String reservationId, String cardNumber) {
		return payRequestWithBody(buyer, reservationId, cardBody(cardNumber));
	}

	protected MockMvcRequestBuilder payRequestWithBody(Buyer buyer, String reservationId, String body) {
		return as(buyer, mvc.post().uri("/api/reservations/{id}/orders", reservationId))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	protected MvcTestResult pay(Buyer buyer, String reservationId, String cardNumber) {
		return mvc.perform(payRequest(buyer, reservationId, cardNumber));
	}

	/** Pays and requires 202; returns the order id. */
	protected String payAccepted(Buyer buyer, String reservationId, String cardNumber) {
		MvcTestResult result = pay(buyer, reservationId, cardNumber);
		assertThat(result).hasStatus(202);
		return text(result, "$.id");
	}

	protected MvcTestResult order(Buyer buyer, String orderId) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/orders/{id}", orderId)));
	}

	protected String orderStatus(Buyer buyer, String orderId) {
		MvcTestResult result = order(buyer, orderId);
		assertThat(result).hasStatusOk();
		return text(result, "$.status");
	}

	/**
	 * Polls (up to 20 s) until the order reaches one of the statuses; returns that response. Fails
	 * at once if the order cannot be read or has settled into a different final status.
	 */
	protected MvcTestResult awaitStatus(Buyer buyer, String orderId, String... statuses) {
		Set<String> expected = Set.of(statuses);
		Set<String> finals = expected.contains("REFUNDED") ? Set.of("PAID", "FAILED", "REFUNDED")
				: Set.of("PAID", "FAILED", "EXPIRED", "REFUNDED");
		AtomicReference<MvcTestResult> last = new AtomicReference<>();
		Awaitility.await().atMost(SETTLE_TIMEOUT).pollInterval(Duration.ofMillis(150)).untilAsserted(() -> {
			MvcTestResult result = order(buyer, orderId);
			if (result.getResponse().getStatus() != 200) {
				throw new IllegalStateException("GET /api/orders/" + orderId + " answered "
						+ result.getResponse().getStatus() + ": " + body(result));
			}
			String status = text(result, "$.status");
			if (!expected.contains(status) && finals.contains(status)) {
				throw new IllegalStateException("order " + orderId + " settled as " + status
						+ " but one of " + expected + " was expected");
			}
			last.set(result);
			assertThat(status).isIn((Object[]) statuses);
		});
		return last.get();
	}

	/**
	 * A card of its own for each buyer, always approved by the gateway: the limit of tickets per card
	 * and event would otherwise be reached by unrelated buyers sharing {@link #APPROVED_CARD}.
	 */
	protected static String cardOf(Buyer buyer) {
		String digits = buyer.email().replaceAll("\\D", "");
		return "424242%010d".formatted(Long.parseLong(digits));
	}

	/** Pays with the buyer's own approved card and waits for the order to be PAID; returns the order id. */
	protected String payAndSettle(Buyer buyer, String reservationId) {
		return payAndSettle(buyer, reservationId, cardOf(buyer));
	}

	protected String payAndSettle(Buyer buyer, String reservationId, String card) {
		String orderId = payAccepted(buyer, reservationId, card);
		awaitStatus(buyer, orderId, "PAID");
		return orderId;
	}

	/** Reserves the seats at the given positions of the show, pays with the buyer's own card and waits for PAID. */
	protected String buySeats(Buyer buyer, SeatedEvent show, int... positions) {
		return buySeatsWithCard(cardOf(buyer), buyer, show, positions);
	}

	protected String buySeatsWithCard(String card, Buyer buyer, SeatedEvent show, int... positions) {
		long[] ids = java.util.Arrays.stream(positions).mapToLong(show::seat).toArray();
		String reservation = reserved(buyer, show.eventId(), seatsBody(show.zoneId(), ids));
		return payAndSettle(buyer, reservation, card);
	}

	protected String buyPlaces(Buyer buyer, GeneralEvent party, int quantity) {
		String reservation = reserved(buyer, party.eventId(), quantityBody(party.zoneId(), quantity));
		return payAndSettle(buyer, reservation);
	}

	protected MvcTestResult tickets(Buyer buyer) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/tickets")));
	}

	protected List<String> ticketCodes(Buyer buyer) {
		MvcTestResult result = tickets(buyer);
		assertThat(result).hasStatusOk();
		return texts(result, "$[*].code");
	}

	// ---------------------------------------------------------------- reading responses

	/** True when the property is JSON null (or absent). */
	protected static boolean isNullAt(MvcTestResult result, String jsonPath) {
		Object value = JsonPath.using(Configuration.defaultConfiguration().addOptions(Option.DEFAULT_PATH_LEAF_TO_NULL))
				.parse(body(result)).read(jsonPath);
		return value == null;
	}

	protected void assertReservationGone(Buyer buyer, String reservationId) {
		assertProblem(view(buyer, reservationId), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- webhook

	protected String newWebhookEventId() {
		return "evt_" + webhookCounter.incrementAndGet() + "_" + UUID.randomUUID();
	}

	protected static String webhookBody(String eventId, String orderId, String outcome) {
		return "{\"eventId\": \"%s\", \"orderId\": \"%s\", \"outcome\": \"%s\"}".formatted(eventId, orderId, outcome);
	}

	/** HMAC-SHA256 of the exact body, in lowercase hexadecimal. */
	protected static String sign(String body, String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** No session and no CSRF token: the gateway has neither. A null signature sends no header. */
	protected MockMvcRequestBuilder webhookRequest(String body, String signature) {
		MockMvcRequestBuilder request = mvc.post().uri("/api/webhooks/payments")
				.contentType(MediaType.APPLICATION_JSON).content(body);
		return signature == null ? request : request.header("X-Signature", signature);
	}

	protected MockMvcRequestBuilder signedWebhookRequest(String body) {
		return webhookRequest(body, sign(body, WEBHOOK_SECRET));
	}

	/** Sends the body signed with the configured secret. */
	protected MvcTestResult webhook(String body) {
		return mvc.perform(signedWebhookRequest(body));
	}

	/** Sends a signed webhook with a fresh event id. */
	protected MvcTestResult webhook(String orderId, String outcome) {
		return webhook(webhookBody(newWebhookEventId(), orderId, outcome));
	}

	// ---------------------------------------------------------------- Redis, only to provoke a failure

	protected void emptyRedis() {
		redisForFailures.execute((RedisCallback<Object>) connection -> {
			connection.serverCommands().flushAll();
			return null;
		});
	}

}
