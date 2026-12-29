package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 17 to 19, and 114 of phase 11: what can be edited in each status. */
class OrganizerEditTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	private MvcTestResult edit(long id, EventBody body) {
		return put(ana, "/api/organizer/events/{id}", body.json(), id);
	}

	private EventBody currentBody(long id) {
		MvcTestResult event = get(ana, "/api/organizer/events/{id}", id);
		List<Zone> zones = new java.util.ArrayList<>();
		List<Number> zoneIds = list(event, "$.zones[*].zoneId");
		List<String> prices = list(event, "$.zones[*].price");
		List<Number> capacities = list(event, "$.zones[*].capacity");
		for (int i = 0; i < zoneIds.size(); i++) {
			zones.add(new Zone(zoneIds.get(i).longValue(), prices.get(i), capacities.get(i) == null ? null : capacities.get(i).intValue()));
		}
		return new EventBody(longOf(event, "$.venueId"), text(event, "$.name"), Instant.parse(text(event, "$.startsAt")),
				Instant.parse(text(event, "$.saleOpensAt")), (int) longOf(event, "$.purchaseLimit"), zones)
				.withSale(Instant.parse(text(event, "$.saleOpensAt")), Instant.parse(text(event, "$.saleClosesAt")));
	}

	// ---------------------------------------------------------------- case 17

	@Test
	void aDraftEditsEverythingIncludingVenueAndZones() {
		long id = draft(ana, venue);
		Venue other = newVenue();
		EventBody changed = validBody(other).withName("New name").withLimit(2)
				.withZones(new Zone(other.general(), "12.50", 80));

		MvcTestResult result = edit(id, changed);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.name")).isEqualTo("New name");
		assertThat(longOf(result, "$.venueId")).isEqualTo(other.id());
		assertThat(longOf(result, "$.purchaseLimit")).isEqualTo(2);
		assertThat(this.<Number>list(result, "$.zones[*].zoneId").stream().map(Number::longValue)).containsExactly(other.general());
		assertThat(this.<String>list(result, "$.zones[*].price")).containsExactly("12.50");
		assertThat(text(result, "$.status")).isEqualTo("DRAFT");
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(body(result));
	}

	@Test
	void editingValidatesLikeCreating() {
		long id = draft(ana, venue);
		var before = body(get(ana, "/api/organizer/events/{id}", id));

		assertThat(code(edit(id, validBody(venue).withName("")))).isEqualTo("VALIDATION_ERROR");
		assertThat(code(edit(id, validBody(venue).withVenue(venue.id() + 1000)))).isEqualTo("INVALID_VENUE");
		assertThat(code(edit(id, validBody(venue).withZones(new Zone(venue.seated(), "1.00", 5))))).isEqualTo("INVALID_ZONES");
		Instant moment = Instant.now().plus(40, ChronoUnit.DAYS);
		assertThat(code(edit(id, validBody(venue).withStartsAt(moment).withSaleOpensAt(moment)))).isEqualTo("INVALID_DATES");
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(before);
	}

	@Test
	void editingAnEventThatDoesNotExistIsNotFound() {
		assertThat(edit(987654, validBody(venue))).hasStatus(404);
	}

	// ---------------------------------------------------------------- case 18

	@Test
	void aRejectedEventEditsEverythingAndStaysRejected() {
		long id = rejected(ana, boss, venue);

		MvcTestResult result = edit(id, validBody(venue).withName("Corrected").withLimit(3));

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.name")).isEqualTo("Corrected");
		assertThat(text(result, "$.status")).isEqualTo("REJECTED");
	}

	// ---------------------------------------------------------------- case 19

	@Test
	void anEventInReviewCannotBeEdited() {
		long id = inReview(ana, venue);
		var before = body(get(ana, "/api/organizer/events/{id}", id));

		MvcTestResult result = edit(id, validBody(venue).withName("Sneaky"));

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("EVENT_NOT_EDITABLE");
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(before);
	}

	// ---------------------------------------------------------------- phase 11, case 114 (replaces cases 20 to 23 and 69)

	/** Nothing at all: neither what buyers have seen nor what the administrator approved. */
	private void assertNothingCanBeEdited(long id) {
		EventBody now = currentBody(id);
		String before = body(get(ana, "/api/organizer/events/{id}", id));
		Venue other = newVenue();

		for (EventBody attempt : List.of(now, now.withName("Renamed"), now.withStartsAt(now.startsAt().plus(1, ChronoUnit.DAYS)),
				now.withLimit(5), now.withCategory("DANCE"), now.withSale(now.saleOpensAt(), now.saleClosesAt().minus(1, ChronoUnit.MINUTES)),
				now.withSaleOpensAt(now.saleOpensAt().plus(5, ChronoUnit.HOURS)),
				now.withZones(new Zone(venue.seated(), "36.00", null), new Zone(venue.general(), "20.00", 300)),
				now.withZones(new Zone(venue.seated(), "35.00", null), new Zone(venue.general(), "20.00", 301)),
				now.withZones(new Zone(venue.seated(), "35.00", null)),
				now.withVenue(other.id()).withZones(new Zone(other.seated(), "35.00", null)))) {
			MvcTestResult result = edit(id, attempt);
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("EVENT_NOT_EDITABLE");
		}
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(before);
	}

	@Test
	void anApprovedEventCannotBeEditedBeforeItsSale() {
		assertNothingCanBeEdited(approved(ana, boss, validBody(venue)));
	}

	@Test
	void anApprovedEventCannotBeEditedDuringItsSale() {
		long id = approved(ana, boss, validBody(venue));
		saleOpenedAt(id, Instant.now().minus(1, ChronoUnit.HOURS));

		assertNothingCanBeEdited(id);
	}

	@Test
	void anApprovedEventCannotBeEditedAfterItsSale() {
		long id = approved(ana, boss, validBody(venue));
		saleOpenedAt(id, Instant.now().minus(5, ChronoUnit.HOURS));

		assertNothingCanBeEdited(id);
	}

	// Case 66
	@Test
	void anEditCannotMakeTheSaleLongerThanTwoHours() {
		EventBody body = validBody(venue);
		long id = draft(ana, body);

		MvcTestResult refused = edit(id, body.withSale(body.saleOpensAt(), body.saleOpensAt().plus(121, ChronoUnit.MINUTES)));

		assertThat(refused).hasStatus(400);
		assertThat(code(refused)).isEqualTo("SALE_TOO_LONG");
		assertThat(edit(id, body.withSale(body.saleOpensAt(), body.saleOpensAt().plus(120, ChronoUnit.MINUTES)))).hasStatusOk();
	}

}
