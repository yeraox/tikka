package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import jakarta.servlet.http.Cookie;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Shared vocabulary for the organizer and administrator tests. Everything goes through the public
 * HTTP API; SQL only arranges accounts' roles, venues, zones, seats and the clock of an event.
 */
public abstract class ManagementApiTest extends IntegrationTest {

	public static final String PASSWORD = "correct horse";

	private final AtomicInteger counter = new AtomicInteger();

	/** A logged-in person. {@code session} is null for an anonymous visitor. */
	public record Person(String email, Cookie session, long id) {
	}

	/** A venue with one numbered and one general zone. */
	public record Venue(long id, long seated, long general) {
	}

	public record Zone(long id, String price, Integer capacity) {

		String json() {
			return "{\"zoneId\": %d, \"price\": %s%s}".formatted(id, price == null ? "null" : "\"" + price + "\"",
					capacity == null ? "" : ", \"capacity\": " + capacity);
		}

	}

	/**
	 * The body to create or edit an event. A null field is left out of the JSON. Without a closing of its own, the
	 * sale lasts two hours. {@code otherDates} are the functions after the first one.
	 */
	public record EventBody(Long venueId, String name, Instant startsAt, Instant saleOpensAt, Instant saleClosesAt,
			Integer purchaseLimit, List<Zone> zones, String category, Integer durationMinutes, List<Instant> otherDates) {

		public EventBody(Long venueId, String name, Instant startsAt, Instant saleOpensAt, Integer purchaseLimit,
				List<Zone> zones) {
			this(venueId, name, startsAt, saleOpensAt, saleOpensAt.plus(2, ChronoUnit.HOURS), purchaseLimit, zones, null, null, null);
		}

		public EventBody withVenue(long id) {
			return new EventBody(id, name, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, zones, category, durationMinutes, otherDates);
		}

		public EventBody withName(String value) {
			return new EventBody(venueId, value, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, zones, category, durationMinutes, otherDates);
		}

		public EventBody withStartsAt(Instant value) {
			return new EventBody(venueId, name, value, saleOpensAt, saleClosesAt, purchaseLimit, zones, category, durationMinutes, otherDates);
		}

		/** Moves the whole sale: it keeps lasting two hours. */
		public EventBody withSaleOpensAt(Instant value) {
			return withSale(value, value == null ? saleClosesAt : value.plus(2, ChronoUnit.HOURS));
		}

		public EventBody withSale(Instant opensAt, Instant closesAt) {
			return new EventBody(venueId, name, startsAt, opensAt, closesAt, purchaseLimit, zones, category, durationMinutes, otherDates);
		}

		public EventBody withLimit(Integer value) {
			return new EventBody(venueId, name, startsAt, saleOpensAt, saleClosesAt, value, zones, category, durationMinutes, otherDates);
		}

		public EventBody withZones(List<Zone> value) {
			return new EventBody(venueId, name, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, value, category, durationMinutes, otherDates);
		}

		public EventBody withZones(Zone... value) {
			return withZones(List.of(value));
		}

		public EventBody withCategory(String value) {
			return new EventBody(venueId, name, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, zones, value, durationMinutes, otherDates);
		}

		public EventBody withDuration(Integer minutes) {
			return new EventBody(venueId, name, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, zones, category, minutes, otherDates);
		}

		public EventBody withOtherDates(Instant... dates) {
			return new EventBody(venueId, name, startsAt, saleOpensAt, saleClosesAt, purchaseLimit, zones, category, durationMinutes, List.of(dates));
		}

		public String json() {
			List<String> fields = new ArrayList<>();
			if (venueId != null) {
				fields.add("\"venueId\": " + venueId);
			}
			if (name != null) {
				fields.add("\"name\": \"" + name + "\"");
			}
			if (startsAt != null) {
				fields.add("\"startsAt\": \"" + startsAt + "\"");
			}
			if (saleOpensAt != null) {
				fields.add("\"saleOpensAt\": \"" + saleOpensAt + "\"");
			}
			if (saleClosesAt != null) {
				fields.add("\"saleClosesAt\": \"" + saleClosesAt + "\"");
			}
			if (purchaseLimit != null) {
				fields.add("\"purchaseLimit\": " + purchaseLimit);
			}
			if (category != null) {
				fields.add("\"category\": \"" + category + "\"");
			}
			if (durationMinutes != null) {
				fields.add("\"durationMinutes\": " + durationMinutes);
			}
			if (otherDates != null) {
				fields.add("\"otherDates\": [" + otherDates.stream().map(d -> "\"" + d + "\"").collect(Collectors.joining(", ")) + "]");
			}
			if (zones != null) {
				fields.add("\"zones\": [" + zones.stream().map(Zone::json).collect(Collectors.joining(", ")) + "]");
			}
			return "{" + String.join(", ", fields) + "}";
		}

	}

	// ---------------------------------------------------------------- people

	/** A registered person with that role, logged in AFTER the role was set (roles come from the session). */
	protected Person person(String role) {
		String email = role.toLowerCase() + counter.incrementAndGet() + "@mail.com";
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD);
		assertThat(withCsrf(mvc.post().uri("/api/auth/register")).contentType(MediaType.APPLICATION_JSON)
				.content(credentials)).hasStatus(201);
		jdbc.update("UPDATE account SET role = ? WHERE email = ?", role, email);
		return login(email);
	}

	protected Person login(String email) {
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD);
		Cookie session = mvc.perform(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
				.content(credentials)).getResponse().getCookie("SESSION");
		assertThat(session).as("session cookie after login").isNotNull();
		Number id = JsonPath.read(body(mvc.perform(mvc.get().uri("/api/auth/me").cookie(session))), "$.id");
		return new Person(email, session, id.longValue());
	}

	protected static final Person ANONYMOUS = new Person(null, null, 0);

	protected Person organizer() {
		return person("ORGANIZER");
	}

	protected Person admin() {
		return person("ADMIN");
	}

	protected Person buyer() {
		return person("BUYER");
	}

	// ---------------------------------------------------------------- calls

	private MockMvcRequestBuilder as(Person who, MockMvcRequestBuilder request) {
		MockMvcRequestBuilder withToken = withCsrf(request);
		return who.session() == null ? withToken : withToken.cookie(who.session());
	}

	protected MvcTestResult get(Person who, String uri, Object... variables) {
		return mvc.perform(as(who, mvc.get().uri(uri, variables)));
	}

	protected MvcTestResult post(Person who, String uri, String json, Object... variables) {
		MockMvcRequestBuilder request = as(who, mvc.post().uri(uri, variables));
		return mvc.perform(json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	protected MvcTestResult put(Person who, String uri, String json, Object... variables) {
		return mvc.perform(as(who, mvc.put().uri(uri, variables)).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	protected MvcTestResult delete(Person who, String uri, Object... variables) {
		return mvc.perform(as(who, mvc.delete().uri(uri, variables)));
	}

	// ---------------------------------------------------------------- scenarios

	protected Venue newVenue() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		return new Venue(venue, fixtures.zone(venue, "Platea", "SEATED"), fixtures.zone(venue, "Pista", "GENERAL"));
	}

	/**
	 * A valid body: both zones of the venue, a sale opening 30 days from now and, on each call, 3 hours
	 * later than the previous one, so that events never get too close to each other by accident. The events themselves
	 * are a day apart, so that they never need the same venue at the same time.
	 */
	protected EventBody validBody(Venue venue) {
		int turn = counter.incrementAndGet();
		Instant opens = Instant.now().plus(30, ChronoUnit.DAYS).plus(3L * turn, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
		return new EventBody(venue.id(), "Event " + System.nanoTime(), opens.plus(30L + turn, ChronoUnit.DAYS), opens, 4,
				List.of(new Zone(venue.seated(), "35.00", null), new Zone(venue.general(), "20.00", 300)));
	}

	/** Creates a draft through the API. */
	protected long draft(Person organizer, EventBody body) {
		MvcTestResult created = post(organizer, "/api/organizer/events", body.json());
		assertThat(created).hasStatus(201);
		return longOf(created, "$.id");
	}

	protected long draft(Person organizer, Venue venue) {
		return draft(organizer, validBody(venue));
	}

	protected long inReview(Person organizer, Venue venue) {
		return inReview(organizer, validBody(venue));
	}

	protected long inReview(Person organizer, EventBody body) {
		long id = draft(organizer, body);
		assertThat(post(organizer, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();
		return id;
	}

	/**
	 * In review with hours that may be taken, as events sent before phase 11 could be: the API refuses to send them now
	 * (case 111), so SQL sets the hours. The administrator's approval is the second barrier.
	 */
	protected long inReviewWithTakenHours(Person organizer, EventBody body) {
		long id = draft(organizer, body);
		jdbc.update("UPDATE event SET status = 'IN_REVIEW' WHERE id = ?", id);
		return id;
	}

	protected long approved(Person organizer, Person admin, EventBody body) {
		long id = inReview(organizer, body);
		assertThat(post(admin, "/api/admin/events/{id}/approve", null, id)).hasStatusOk();
		return id;
	}

	protected long rejected(Person organizer, Person admin, Venue venue) {
		long id = inReview(organizer, venue);
		assertThat(post(admin, "/api/admin/events/{id}/reject", "{\"reason\": \"Needs work\"}", id)).hasStatusOk();
		return id;
	}

	/** Arranges the clock: the sale of the event opened (or opens) at that moment, for two hours. */
	protected void saleOpenedAt(long eventId, Instant moment) {
		fixtures.saleWindow(eventId, moment, moment.plus(2, ChronoUnit.HOURS));
	}

	protected String statusOf(Person organizer, long eventId) {
		MvcTestResult event = get(organizer, "/api/organizer/events/{id}", eventId);
		assertThat(event).hasStatusOk();
		return text(event, "$.status");
	}

	protected boolean isInPublicCatalog(long eventId) {
		return mvc.perform(mvc.get().uri("/api/events/{id}", eventId)).getResponse().getStatus() == 200;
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

	protected static long longOf(MvcTestResult result, String jsonPath) {
		Number value = JsonPath.read(body(result), jsonPath);
		return value.longValue();
	}

	protected static <T> List<T> list(MvcTestResult result, String jsonPath) {
		return JsonPath.read(body(result), jsonPath);
	}

	protected static List<Long> ids(MvcTestResult result) {
		List<Number> values = JsonPath.read(body(result), "$[*].id");
		return values.stream().map(Number::longValue).toList();
	}

	protected static String code(MvcTestResult result) {
		return JsonPath.read(body(result), "$.code");
	}

}
