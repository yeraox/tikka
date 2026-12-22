package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.awaitility.Awaitility;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.booking.BookingApiTest;

/**
 * Reservation vocabulary plus paying with the simulated gateway and answering as the gateway
 * does (signed webhook). Shared by the phase 7 tests (real time and recommendations), which need
 * to sell seats and places. Everything goes through the public HTTP API.
 */
@SpringBootTest(properties = { PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY,
		PaymentApiTest.NO_RECONCILIATION })
public abstract class PaymentApiTest extends BookingApiTest {

	public static final String WEBHOOK_SECRET = "test-webhook-secret";

	public static final String SECRET_PROPERTY = "tikka.payment.webhook-secret=" + WEBHOOK_SECRET;

	public static final String FAST_GATEWAY = "tikka.payment.gateway-delay=PT0.3S";

	public static final String NO_RECONCILIATION = "tikka.reconciliation.interval=PT1H";

	/** The simulated gateway approves this card. */
	public static final String APPROVED_CARD = "4242424242424242";

	public static final String DECLINED_CARD = "4000000000000002";

	/** The simulated gateway never answers this one. */
	public static final String SILENT_CARD = "4000000000009999";

	private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);

	private final AtomicInteger webhookCounter = new AtomicInteger();

	// ---------------------------------------------------------------- paying

	protected static String cardBody(String cardNumber) {
		return "{\"cardNumber\": \"%s\"}".formatted(cardNumber);
	}

	protected MockMvcRequestBuilder payRequest(Buyer buyer, String reservationId, String cardNumber) {
		return as(buyer, mvc.post().uri("/api/reservations/{id}/orders", reservationId))
				.contentType(MediaType.APPLICATION_JSON).content(cardBody(cardNumber));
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

	/** Polls (up to 20 s) until the order reaches one of the statuses. */
	protected void awaitStatus(Buyer buyer, String orderId, String... statuses) {
		Set<String> expected = Set.of(statuses);
		AtomicReference<String> last = new AtomicReference<>();
		Awaitility.await().atMost(SETTLE_TIMEOUT).pollInterval(Duration.ofMillis(150)).untilAsserted(() -> {
			MvcTestResult result = order(buyer, orderId);
			assertThat(result).hasStatusOk();
			last.set(text(result, "$.status"));
			assertThat(last.get()).isIn(expected);
		});
	}

	/** A card of its own for each buyer, always approved: the limit per card and event is not reached by unrelated buyers. */
	protected static String cardOf(Buyer buyer) {
		String digits = buyer.email().replaceAll("\\D", "");
		return "424242%010d".formatted(Long.parseLong(digits));
	}

	/** Pays with the buyer's own approved card and waits for the order to be PAID; returns the order id. */
	protected String payAndSettle(Buyer buyer, String reservationId) {
		String orderId = payAccepted(buyer, reservationId, cardOf(buyer));
		awaitStatus(buyer, orderId, "PAID");
		return orderId;
	}

	/** Reserves the seats at the given positions, pays with the buyer's own card and waits for PAID. */
	protected String buySeats(Buyer buyer, SeatedEvent show, int... positions) {
		long[] ids = java.util.Arrays.stream(positions).mapToLong(show::seat).toArray();
		String reservation = reserved(buyer, show.eventId(), seatsBody(show.zoneId(), ids));
		return payAndSettle(buyer, reservation);
	}

	protected String buyPlaces(Buyer buyer, long eventId, long zoneId, int quantity) {
		String reservation = reserved(buyer, eventId, quantityBody(zoneId, quantity));
		return payAndSettle(buyer, reservation);
	}

	// ---------------------------------------------------------------- webhook

	protected String newWebhookEventId() {
		return "evt_" + webhookCounter.incrementAndGet() + "_" + UUID.randomUUID();
	}

	public static String webhookBody(String eventId, String orderId, String outcome) {
		return "{\"eventId\": \"%s\", \"orderId\": \"%s\", \"outcome\": \"%s\"}".formatted(eventId, orderId, outcome);
	}

	/** HMAC-SHA256 of the exact body, in lowercase hexadecimal. */
	public static String sign(String body, String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** Sends the body signed with the configured secret: no session and no CSRF token, the gateway has neither. */
	protected MvcTestResult webhook(String body) {
		return mvc.perform(mvc.post().uri("/api/webhooks/payments").contentType(MediaType.APPLICATION_JSON)
				.content(body).header("X-Signature", sign(body, WEBHOOK_SECRET)));
	}

	/** Sends a signed webhook with a fresh event id. */
	protected MvcTestResult webhook(String orderId, String outcome) {
		return webhook(webhookBody(newWebhookEventId(), orderId, outcome));
	}

}
