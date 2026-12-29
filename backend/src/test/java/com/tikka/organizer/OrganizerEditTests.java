package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 17 to 23: what can be edited in each status. */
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

	// ---------------------------------------------------------------- case 20

	@Test
	void anApprovedEventBeforeTheSaleChangesNameStartLimitPricesAndCapacities() {
		long id = approved(ana, boss, validBody(venue));
		EventBody now = currentBody(id);
		EventBody changed = now.withName("Renamed").withStartsAt(now.startsAt().plus(1, ChronoUnit.DAYS)).withLimit(5)
				.withZones(new Zone(venue.seated(), "40.00", null), new Zone(venue.general(), "25.00", 400));

		MvcTestResult result = edit(id, changed);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.name")).isEqualTo("Renamed");
		assertThat(Instant.parse(text(result, "$.startsAt"))).isEqualTo(changed.startsAt());
		assertThat(longOf(result, "$.purchaseLimit")).isEqualTo(5);
		assertThat(this.<String>list(result, "$.zones[?(@.zoneId==" + venue.seated() + ")].price")).containsExactly("40.00");
		assertThat(this.<Number>list(result, "$.zones[?(@.zoneId==" + venue.general() + ")].capacity").get(0).intValue()).isEqualTo(400);
		assertThat(text(result, "$.status")).isEqualTo("APPROVED");
	}

	@Test
	void anApprovedEventBeforeTheSaleCannotChangeTheOpeningTheVenueOrTheZones() {
		long id = approved(ana, boss, validBody(venue));
		EventBody now = currentBody(id);
		Venue other = newVenue();

		for (EventBody attempt : List.of(
				now.withSaleOpensAt(now.saleOpensAt().plus(5, ChronoUnit.HOURS)),
				now.withVenue(other.id()).withZones(new Zone(other.seated(), "35.00", null), new Zone(other.general(), "20.00", 300)),
				now.withZones(new Zone(venue.seated(), "35.00", null)))) {
			MvcTestResult result = edit(id, attempt);
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("EVENT_NOT_EDITABLE");
		}
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(body(get(ana, "/api/organizer/events/{id}", id)));
		assertThat(currentBody(id).saleOpensAt()).isEqualTo(now.saleOpensAt());
		assertThat(currentBody(id).venueId()).isEqualTo(venue.id());
		assertThat(currentBody(id).zones()).hasSize(2);
	}

	// Phase 11, sale windows
	@Test
	void theClosingChangesUntilTheSaleOpensAndIsLockedAfter() {
		EventBody body = validBody(venue);
		long id = approved(ana, boss, body.withSale(body.saleOpensAt(), body.saleOpensAt().plus(1, ChronoUnit.HOURS)));
		EventBody now = currentBody(id);
		Instant later = now.saleOpensAt().plus(2, ChronoUnit.HOURS);

		assertThat(edit(id, now.withSale(now.saleOpensAt(), later))).hasStatusOk();
		assertThat(currentBody(id).saleClosesAt()).isEqualTo(later);

		Instant opened = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
		fixtures.saleWindow(id, opened, opened.plus(1, ChronoUnit.HOURS));
		EventBody open = currentBody(id);
		MvcTestResult result = edit(id, open.withSale(open.saleOpensAt(), open.saleClosesAt().plus(30, ChronoUnit.MINUTES)));
		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_OPEN_LOCKED");
		assertThat(currentBody(id).saleClosesAt()).isEqualTo(open.saleClosesAt());
	}

	// ---------------------------------------------------------------- phase 11, cases 66 and 69: the new closing

	private static Instant minutesAfter(Instant moment, long minutes) {
		return moment.plus(minutes, ChronoUnit.MINUTES);
	}

	/** The body of an event that sells for an hour. */
	private EventBody anHourOfSale() {
		EventBody body = validBody(venue);
		return body.withSale(body.saleOpensAt(), minutesAfter(body.saleOpensAt(), 60));
	}

	/** An approved event that opens those minutes after the opening of the other one. */
	private long approvedOpening(EventBody other, long minutes) {
		return approved(ana, boss, validBody(venue).withSaleOpensAt(minutesAfter(other.saleOpensAt(), minutes)));
	}

	private MvcTestResult closeAfter(long id, long minutes) {
		EventBody now = currentBody(id);
		return edit(id, now.withName("Another closing").withSale(now.saleOpensAt(), minutesAfter(now.saleOpensAt(), minutes)));
	}

	/** Returns the refusal. */
	private MvcTestResult assertUnchangedBy(long id, java.util.function.Supplier<MvcTestResult> refusedEdit, int status, String code) {
		String before = body(get(ana, "/api/organizer/events/{id}", id));

		MvcTestResult result = refusedEdit.get();

		assertThat(result).hasStatus(status);
		assertThat(code(result)).isEqualTo(code);
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(before);
		return result;
	}

	// Case 66
	@Test
	void anEditCannotMakeTheSaleLongerThanTwoHours() {
		long approved = approved(ana, boss, anHourOfSale());
		long draft = draft(ana, anHourOfSale());

		for (long id : new long[] { approved, draft }) {
			assertUnchangedBy(id, () -> closeAfter(id, 121), 400, "SALE_TOO_LONG");
			assertThat(closeAfter(id, 120)).hasStatusOk();
		}
	}

	// Case 69
	@Test
	void theClosingOfAnApprovedEventStaysThirtyMinutesAwayFromTheNextApprovedSale() {
		EventBody body = anHourOfSale();
		long id = approved(ana, boss, body);
		long next = approvedOpening(body, 120);

		MvcTestResult refused = assertUnchangedBy(id, () -> closeAfter(id, 91), 409, "SALE_OPENING_TOO_CLOSE");
		assertThat(longOf(refused, "$.conflictingEventId")).isEqualTo(next);

		assertThat(closeAfter(id, 90)).hasStatusOk();
		assertThat(currentBody(id).saleClosesAt()).isEqualTo(minutesAfter(body.saleOpensAt(), 90));
	}

	// Case 69
	@Test
	void theClosingOfAnApprovedEventCannotReachTheNextApprovedSale() {
		EventBody body = anHourOfSale();
		long id = approved(ana, boss, body);
		approvedOpening(body, 100);

		assertUnchangedBy(id, () -> closeAfter(id, 120), 409, "SALE_OPENING_TOO_CLOSE");
	}

	// Case 69
	@Test
	void aSaleThatIsNotApprovedDoesNotLimitTheClosing() {
		EventBody body = anHourOfSale();
		long id = approved(ana, boss, body);
		inReview(ana, validBody(venue).withSaleOpensAt(minutesAfter(body.saleOpensAt(), 90)));

		assertThat(closeAfter(id, 120)).hasStatusOk();
	}

	// Case 69
	/** Sales approved under older rules can be closer than 30 minutes: SQL stands for them. */
	@Test
	void withASaleAlreadyTooCloseTheClosingCanStayOrComeForwardButNotGetCloser() {
		EventBody body = anHourOfSale();
		long id = approved(ana, boss, body);
		long next = approved(ana, boss, validBody(venue));
		saleOpenedAt(next, minutesAfter(body.saleOpensAt(), 70));

		assertUnchangedBy(id, () -> closeAfter(id, 65), 409, "SALE_OPENING_TOO_CLOSE");
		assertThat(edit(id, currentBody(id).withName("Same closing"))).hasStatusOk();
		assertThat(closeAfter(id, 50)).hasStatusOk();
		assertThat(currentBody(id).saleClosesAt()).isEqualTo(minutesAfter(body.saleOpensAt(), 50));
	}

	// ---------------------------------------------------------------- case 21

	private long approvedWithOpenSale() {
		long id = approved(ana, boss, validBody(venue));
		saleOpenedAt(id, Instant.now().minus(1, ChronoUnit.HOURS));
		return id;
	}

	@Test
	void anApprovedEventWithOpenSaleChangesOnlyNameAndStart() {
		long id = approvedWithOpenSale();
		EventBody now = currentBody(id);

		MvcTestResult result = edit(id, now.withName("Renamed live").withStartsAt(now.startsAt().plus(2, ChronoUnit.DAYS)));

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.name")).isEqualTo("Renamed live");
		assertThat(Instant.parse(text(result, "$.startsAt"))).isEqualTo(now.startsAt().plus(2, ChronoUnit.DAYS));
	}

	@Test
	void withTheSaleOpenPricesCapacitiesAndTheLimitAreLocked() {
		long id = approvedWithOpenSale();
		EventBody now = currentBody(id);
		var before = body(get(ana, "/api/organizer/events/{id}", id));

		for (EventBody attempt : List.of(
				now.withZones(new Zone(venue.seated(), "36.00", null), new Zone(venue.general(), "20.00", 300)),
				now.withZones(new Zone(venue.seated(), "35.00", null), new Zone(venue.general(), "20.00", 301)),
				now.withLimit(5))) {
			MvcTestResult result = edit(id, attempt);
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("SALE_OPEN_LOCKED");
		}
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).isEqualTo(before);
	}

	@Test
	void withTheSaleOpenTheOpeningTheVenueAndTheZonesStayNotEditable() {
		long id = approvedWithOpenSale();
		EventBody now = currentBody(id);

		MvcTestResult opening = edit(id, now.withSaleOpensAt(now.saleOpensAt().minus(1, ChronoUnit.HOURS)));
		MvcTestResult zones = edit(id, now.withZones(new Zone(venue.seated(), "35.00", null)));

		assertThat(opening).hasStatus(409);
		assertThat(code(opening)).isEqualTo("EVENT_NOT_EDITABLE");
		assertThat(zones).hasStatus(409);
		assertThat(code(zones)).isEqualTo("EVENT_NOT_EDITABLE");
	}

	// ---------------------------------------------------------------- case 22

	@Test
	void sendingTheSamePricesAndOpeningAgainIsNotAChange() {
		long open = approvedWithOpenSale();
		long pending = approved(ana, boss, validBody(venue));

		assertThat(edit(open, currentBody(open))).hasStatusOk();
		assertThat(edit(pending, currentBody(pending))).hasStatusOk();
	}

	// ---------------------------------------------------------------- case 23

	@Test
	void aroundAnEditedApprovedEventThePublicCatalogShowsTheNewData() {
		long id = approved(ana, boss, validBody(venue));
		EventBody now = currentBody(id);

		assertThat(edit(id, now.withName("Public rename").withZones(new Zone(venue.seated(), "41.50", null),
				new Zone(venue.general(), "20.00", 300)))).hasStatusOk();

		MvcTestResult detail = mvc.perform(mvc.get().uri("/api/events/{id}", id));
		assertThat(detail).hasStatusOk();
		assertThat(text(detail, "$.name")).isEqualTo("Public rename");
		assertThat(this.<Number>list(detail, "$.zones[?(@.id==" + venue.seated() + ")].price").get(0).doubleValue()).isEqualTo(41.5);
	}

}
