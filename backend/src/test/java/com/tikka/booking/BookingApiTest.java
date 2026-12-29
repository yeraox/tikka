package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import jakarta.servlet.http.Cookie;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;
import com.tikka.IntegrationTest;

/**
 * Shared vocabulary for the reservation tests. Everything goes through the public HTTP API; SQL
 * is used only to arrange venues, zones, seats and events (see {@code TestFixtures}).
 */
public abstract class BookingApiTest extends IntegrationTest {

	public static final String PASSWORD = "correct horse";

	private final AtomicInteger buyerCounter = new AtomicInteger();

	/** A registered buyer holding a logged-in session. */
	public record Buyer(String email, Cookie session) {
	}

	/** An approved event, with sales open, whose zone is numbered. */
	public record SeatedEvent(long venueId, long eventId, long zoneId, long[] seatIds) {
		public long seat(int index) {
			return seatIds[index];
		}
	}

	/** An approved event, with sales open, whose zone is general admission. */
	public record GeneralEvent(long venueId, long eventId, long zoneId, int capacity) {
	}

	// ---------------------------------------------------------------- accounts

	protected Buyer newBuyer() {
		String email = "buyer" + buyerCounter.incrementAndGet() + "@mail.com";
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD);
		assertThat(withCsrf(mvc.post().uri("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
				.content(credentials)).hasStatus(201);
		Cookie session = mvc.perform(withCsrf(mvc.post().uri("/api/auth/login"))
				.contentType(MediaType.APPLICATION_JSON).content(credentials)).getResponse().getCookie("SESSION");
		assertThat(session).as("session cookie after login").isNotNull();
		return new Buyer(email, session);
	}

	/** An account with another role (ORGANIZER or ADMIN), signed in. Uses the same record as a buyer. */
	protected Buyer newAccountWithRole(String role) {
		String email = role.toLowerCase(java.util.Locale.ROOT) + buyerCounter.incrementAndGet() + "@mail.com";
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD);
		assertThat(withCsrf(mvc.post().uri("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
				.content(credentials)).hasStatus(201);
		jdbc.update("UPDATE account SET role = ? WHERE email = ?", role, email);
		Cookie session = mvc.perform(withCsrf(mvc.post().uri("/api/auth/login"))
				.contentType(MediaType.APPLICATION_JSON).content(credentials)).getResponse().getCookie("SESSION");
		assertThat(session).as("session cookie after login").isNotNull();
		return new Buyer(email, session);
	}

	protected List<Buyer> newBuyers(int count) {
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<Buyer>> pending = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				pending.add(pool.submit(this::newBuyer));
			}
			List<Buyer> buyers = new ArrayList<>();
			for (Future<Buyer> buyer : pending) {
				buyers.add(buyer.get(60, TimeUnit.SECONDS));
			}
			return buyers;
		}
		catch (Exception e) {
			throw new IllegalStateException("could not create the buyers", e);
		}
		finally {
			pool.shutdown();
		}
	}

	// ---------------------------------------------------------------- scenarios

	/** A new venue with one numbered zone of {@code seatCount} seats (row A) and an event with sales open. */
	protected SeatedEvent seatedEvent(int seatCount) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		return openSale(venue, zone, fixtures.seats(zone, "A", seatCount));
	}

	/** Same as {@link #seatedEvent(int)} but the sale opens at {@code saleOpensAt}. */
	protected SeatedEvent seatedEventWithSaleOpeningAt(int seatCount, Instant saleOpensAt) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		long[] seats = fixtures.seats(zone, "A", seatCount);
		long event = fixtures.event(venue, "Event " + System.nanoTime(), "APPROVED",
				Instant.now().plus(30, ChronoUnit.DAYS), saleOpensAt);
		fixtures.eventZone(event, zone, "50.00", seatCount);
		return new SeatedEvent(venue, event, zone, seats);
	}

	/** Publishes an event with sales open for a zone whose seats already exist. */
	protected SeatedEvent openSale(long venue, long zone, long[] seatIds) {
		long event = fixtures.approvedEvent(venue, "Event " + System.nanoTime(), 30);
		fixtures.eventZone(event, zone, "50.00", seatIds.length);
		return new SeatedEvent(venue, event, zone, seatIds);
	}

	/** A second event in the same venue and zone, so the same seats exist in two events. They are sold in turns. */
	protected SeatedEvent anotherEventInTheSameVenue(SeatedEvent show) {
		return openSale(show.venueId(), show.zoneId(), show.seatIds());
	}

	protected GeneralEvent generalEvent(int capacity) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Floor", "GENERAL");
		long event = fixtures.approvedEvent(venue, "Event " + System.nanoTime(), 30);
		fixtures.eventZone(event, zone, "30.00", capacity);
		return new GeneralEvent(venue, event, zone, capacity);
	}

	// ---------------------------------------------------------------- one sale at a time

	/** Time passes: the sale of the event finished days ago. Its reservations are not touched. */
	protected void saleIsOver(long eventId) {
		fixtures.saleIsOver(eventId);
	}

	/** Time passes: the sale of the event opened a minute ago, and any other is over. */
	protected void saleIsOpen(long eventId) {
		fixtures.onSale(eventId);
	}

	// ---------------------------------------------------------------- request bodies

	protected static String seatsBody(long zoneId, long... seatIds) {
		return seatsBody(zoneId, false, seatIds);
	}

	protected static String seatsBody(long zoneId, boolean accessibilityDeclared, long... seatIds) {
		String ids = java.util.Arrays.stream(seatIds).mapToObj(Long::toString).collect(Collectors.joining(", "));
		return "{\"zoneId\": %d, \"seatIds\": [%s], \"accessibilityDeclared\": %s}"
				.formatted(zoneId, ids, accessibilityDeclared);
	}

	protected static String quantityBody(long zoneId, int quantity) {
		return "{\"zoneId\": %d, \"quantity\": %d}".formatted(zoneId, quantity);
	}

	// ---------------------------------------------------------------- calls

	protected MockMvcRequestBuilder as(Buyer buyer, MockMvcRequestBuilder request) {
		return withCsrf(request).cookie(buyer.session());
	}

	// ---------------------------------------------------------------- purchase session (checkout)

	/** Opens (or returns) the buyer's purchase session for the event, during its sale: POST /api/events/{id}/checkout. */
	protected MvcTestResult checkout(Buyer buyer, long eventId) {
		fixtures.visit(eventId);
		return mvc.perform(as(buyer, mvc.post().uri("/api/events/{eventId}/checkout", eventId)));
	}

	/**
	 * A reservation request as the storefront makes it: reserving needs a purchase session, so it first opens
	 * one (or picks up the live one, whatever its outcome); use {@link #reserveWithoutCheckoutRequest} to skip that.
	 */
	protected MockMvcRequestBuilder reserveRequest(Buyer buyer, long eventId, String body) {
		checkout(buyer, eventId);
		return reserveWithoutCheckoutRequest(buyer, eventId, body);
	}

	protected MockMvcRequestBuilder reserveWithoutCheckoutRequest(Buyer buyer, long eventId, String body) {
		fixtures.visit(eventId);
		return as(buyer, mvc.post().uri("/api/events/{eventId}/reservations", eventId))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	protected MvcTestResult reserveWithoutCheckout(Buyer buyer, long eventId, String body) {
		return mvc.perform(reserveWithoutCheckoutRequest(buyer, eventId, body));
	}

	/** What the buyer has in an event: GET /api/me/events/{id}/purchase. */
	protected MvcTestResult purchaseStatus(Buyer buyer, long eventId) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/me/events/{eventId}/purchase", eventId)));
	}

	protected MvcTestResult reserve(Buyer buyer, long eventId, String body) {
		return mvc.perform(reserveRequest(buyer, eventId, body));
	}

	/** Reserves and requires success; returns the reservation id. */
	protected String reserved(Buyer buyer, long eventId, String body) {
		return idOfCreated(reserve(buyer, eventId, body));
	}

	protected String idOfCreated(MvcTestResult created) {
		assertThat(created).hasStatus(201);
		return text(created, "$.id");
	}

	protected MvcTestResult myReservations(Buyer buyer) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/reservations")));
	}

	protected MvcTestResult view(Buyer buyer, String reservationId) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/reservations/{id}", reservationId)));
	}

	protected MvcTestResult extend(Buyer buyer, String reservationId) {
		return mvc.perform(as(buyer, mvc.post().uri("/api/reservations/{id}/extend", reservationId)));
	}

	protected MvcTestResult release(Buyer buyer, String reservationId) {
		return mvc.perform(as(buyer, mvc.delete().uri("/api/reservations/{id}", reservationId)));
	}

	/** Public: no session needed. */
	protected MvcTestResult seatList(long eventId, long zoneId) {
		return mvc.perform(mvc.get().uri("/api/events/{eventId}/zones/{zoneId}/seats", eventId, zoneId));
	}

	/** Public: no session needed. */
	protected MvcTestResult availability(long eventId, long zoneId) {
		return mvc.perform(mvc.get().uri("/api/events/{eventId}/zones/{zoneId}/availability", eventId, zoneId));
	}

	// ---------------------------------------------------------------- reading responses

	protected static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	protected static String text(MvcTestResult result, String jsonPath) {
		return JsonPath.read(body(result), jsonPath);
	}

	protected static int number(MvcTestResult result, String jsonPath) {
		Number value = JsonPath.read(body(result), jsonPath);
		return value.intValue();
	}

	protected static boolean flag(MvcTestResult result, String jsonPath) {
		return JsonPath.read(body(result), jsonPath);
	}

	protected static List<Long> longs(MvcTestResult result, String jsonPath) {
		List<Number> values = JsonPath.read(body(result), jsonPath);
		return values.stream().map(Number::longValue).toList();
	}

	protected static List<String> texts(MvcTestResult result, String jsonPath) {
		return JsonPath.read(body(result), jsonPath);
	}

	protected static Instant expiresAt(MvcTestResult result) {
		assertThat(result.getResponse().getStatus()).as("status of the response carrying expiresAt").isBetween(200, 299);
		return Instant.parse(text(result, "$.expiresAt"));
	}

	/** Seat id to status for every seat of the zone, as any visitor sees it. */
	protected Map<Long, String> seatStatuses(long eventId, long zoneId) {
		MvcTestResult seats = seatList(eventId, zoneId);
		assertThat(seats).hasStatusOk();
		List<Long> ids = longs(seats, "$[*].id");
		List<String> statuses = texts(seats, "$[*].status");
		Map<Long, String> byId = new LinkedHashMap<>();
		for (int i = 0; i < ids.size(); i++) {
			byId.put(ids.get(i), statuses.get(i));
		}
		return byId;
	}

	protected Set<Long> heldSeats(long eventId, long zoneId) {
		Set<Long> held = new LinkedHashSet<>();
		seatStatuses(eventId, zoneId).forEach((id, status) -> {
			if (status.equals("HELD")) {
				held.add(id);
			}
		});
		return held;
	}

	protected int availablePlaces(long eventId, long zoneId) {
		MvcTestResult result = availability(eventId, zoneId);
		assertThat(result).hasStatusOk();
		return number(result, "$.available");
	}

	protected void assertProblem(MvcTestResult result, int status, String code) {
		assertThat(result).hasStatus(status).bodyJson()
				.isLenientlyEqualTo("{\"status\": %d, \"code\": \"%s\"}".formatted(status, code));
	}

	// ---------------------------------------------------------------- time and concurrency

	/** Waits until the clock is {@code margin} past {@code instant}: clearly expired, not borderline. */
	protected static void waitUntilAfter(Instant instant, Duration margin) {
		long millis = Duration.between(Instant.now(), instant.plus(margin)).toMillis();
		if (millis > 0) {
			try {
				Thread.sleep(millis);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
		}
	}

	/** Performs all the requests at the same moment, each on its own thread. Requests are built beforehand. */
	protected List<MvcTestResult> performSimultaneously(List<MockMvcRequestBuilder> requests) {
		ExecutorService pool = Executors.newFixedThreadPool(requests.size());
		CountDownLatch ready = new CountDownLatch(requests.size());
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<MvcTestResult>> pending = new ArrayList<>();
			for (MockMvcRequestBuilder request : requests) {
				Callable<MvcTestResult> task = () -> {
					ready.countDown();
					start.await();
					return mvc.perform(request);
				};
				pending.add(pool.submit(task));
			}
			ready.await();
			start.countDown();
			List<MvcTestResult> results = new ArrayList<>();
			for (Future<MvcTestResult> result : pending) {
				results.add(result.get(60, TimeUnit.SECONDS));
			}
			return results;
		}
		catch (Exception e) {
			throw new IllegalStateException("simultaneous requests failed", e);
		}
		finally {
			pool.shutdownNow();
		}
	}

	protected static long count(List<MvcTestResult> results, int status) {
		return results.stream().filter(result -> result.getResponse().getStatus() == status).count();
	}

}
