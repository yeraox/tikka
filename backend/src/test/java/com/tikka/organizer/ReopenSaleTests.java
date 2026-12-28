package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;

/**
 * An organizer opens a finished sale again to sell what was left. SQL moves the sale window only to stand
 * for the time passing; every reopening goes through the API.
 */
class ReopenSaleTests extends PaymentApiTest {

	private Buyer organizer;

	private Buyer ana;

	private GeneralEvent party;

	/** Tomorrow: the opening of a valid reopening. */
	private Instant opens;

	@BeforeEach
	void arrange() {
		organizer = newAccountWithRole("ORGANIZER");
		ana = newBuyer();
		party = generalEvent(10);
		mine(party.eventId());
		opens = now().plus(1, ChronoUnit.DAYS);
	}

	// ---------------------------------------------------------------- helpers

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.SECONDS);
	}

	private void mine(long eventId) {
		fixtures.organizedBy(eventId, fixtures.accountId(organizer.email()));
	}

	/** The current window finished a moment ago. */
	private void close(long eventId) {
		fixtures.saleWindow(eventId, Instant.now().minus(3, ChronoUnit.HOURS), Instant.now().minusSeconds(2));
	}

	/** Time passes until the current window is open. */
	private void windowStarts(long eventId) {
		fixtures.saleWindow(eventId, Instant.now().minus(1, ChronoUnit.MINUTES), Instant.now().plus(2, ChronoUnit.HOURS));
	}

	private void startsAt(long eventId, Instant instant) {
		jdbc.update("UPDATE event SET starts_at = ? WHERE id = ?", java.sql.Timestamp.from(instant), eventId);
	}

	private static String dates(Instant opensAt, Instant closesAt) {
		return "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}".formatted(opensAt, closesAt);
	}

	private MvcTestResult reopen(Buyer who, long eventId, String json) {
		return mvc.perform(as(who, mvc.post().uri("/api/organizer/events/{id}/reopen", eventId))
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private MvcTestResult reopen(long eventId, Instant opensAt, Instant closesAt) {
		return reopen(organizer, eventId, dates(opensAt, closesAt));
	}

	/** A reopening whose dates are always right. */
	private MvcTestResult reopen(long eventId) {
		return reopen(eventId, opens, opens.plus(2, ChronoUnit.HOURS));
	}

	private String organizerView(long eventId) {
		MvcTestResult view = mvc.perform(as(organizer, mvc.get().uri("/api/organizer/events/{id}", eventId)));
		assertThat(view).hasStatusOk();
		return body(view);
	}

	private void assertRefused(long eventId, String json, int status, String code) {
		String before = organizerView(eventId);

		assertProblem(reopen(organizer, eventId, json), status, code);

		assertThat(organizerView(eventId)).isEqualTo(before);
	}

	private void assertRefused(long eventId, int status, String code) {
		assertRefused(eventId, dates(opens, opens.plus(2, ChronoUnit.HOURS)), status, code);
	}

	// ---------------------------------------------------------------- reopening

	@Test
	void aFinishedSaleWithPlacesLeftOpensAgainWithTheNewWindow() {
		close(party.eventId());

		MvcTestResult result = reopen(party.eventId(), opens, opens.plus(3, ChronoUnit.HOURS));

		assertThat(result).hasStatusOk();
		assertThat(longs(result, "$.zones[*].zoneId")).containsExactly(party.zoneId());
		assertThat(number(result, "$.id")).isEqualTo((int) party.eventId());
		assertThat(text(result, "$.status")).isEqualTo("APPROVED");
		assertThat(Instant.parse(text(result, "$.saleOpensAt"))).isEqualTo(opens);
		assertThat(Instant.parse(text(result, "$.saleClosesAt"))).isEqualTo(opens.plus(3, ChronoUnit.HOURS));
		assertThat(organizerView(party.eventId())).isEqualTo(body(result));
	}

	@Test
	void thePublicPageShowsTheNewWindow() {
		close(party.eventId());
		assertThat(reopen(party.eventId())).hasStatusOk();

		MvcTestResult detail = mvc.perform(mvc.get().uri("/api/events/{id}", party.eventId()));

		assertThat(Instant.parse(text(detail, "$.saleOpensAt"))).isEqualTo(opens);
		assertThat(Instant.parse(text(detail, "$.saleClosesAt"))).isEqualTo(opens.plus(2, ChronoUnit.HOURS));
	}

	@Test
	void itCanBeReopenedAsManyTimesAsNeeded() {
		for (int time = 1; time <= 4; time++) {
			close(party.eventId());
			assertThat(reopen(party.eventId())).as("reopening %d", time).hasStatusOk();
		}
	}

	// ---------------------------------------------------------------- who

	@Test
	void onlyAnOrganizerCanReopen() {
		close(party.eventId());
		String before = organizerView(party.eventId());
		String json = dates(opens, opens.plus(2, ChronoUnit.HOURS));

		assertThat(reopen(ana, party.eventId(), json)).hasStatus(403);
		assertThat(reopen(newAccountWithRole("ADMIN"), party.eventId(), json)).hasStatus(403);
		assertThat(mvc.perform(withCsrf(mvc.post().uri("/api/organizer/events/{id}/reopen", party.eventId()))
				.contentType(MediaType.APPLICATION_JSON).content(json))).hasStatus(401);

		assertThat(organizerView(party.eventId())).isEqualTo(before);
	}

	@Test
	void withoutTheCsrfTokenItIsForbidden() {
		close(party.eventId());
		String before = organizerView(party.eventId());

		assertThat(mvc.perform(mvc.post().uri("/api/organizer/events/{id}/reopen", party.eventId())
				.cookie(organizer.session()).contentType(MediaType.APPLICATION_JSON)
				.content(dates(opens, opens.plus(2, ChronoUnit.HOURS))))).hasStatus(403);

		assertThat(organizerView(party.eventId())).isEqualTo(before);
	}

	@Test
	void somebodyElsesEventOrAnUnknownOneIsNotFound() {
		close(party.eventId());
		String before = organizerView(party.eventId());
		String json = dates(opens, opens.plus(2, ChronoUnit.HOURS));

		assertProblem(reopen(newAccountWithRole("ORGANIZER"), party.eventId(), json), 404, "EVENT_NOT_FOUND");
		assertProblem(reopen(organizer, party.eventId() + 1000, json), 404, "EVENT_NOT_FOUND");

		assertThat(organizerView(party.eventId())).isEqualTo(before);
	}

	// ---------------------------------------------------------------- the state of the event

	@Test
	void anEventThatIsNotApprovedCannotBeReopened() {
		for (String status : List.of("DRAFT", "IN_REVIEW", "REJECTED")) {
			long event = fixtures.event(party.venueId(), "Event " + status, status, now().plus(30, ChronoUnit.DAYS),
					now().minus(3, ChronoUnit.HOURS), now().minus(1, ChronoUnit.HOURS));
			fixtures.eventZone(event, party.zoneId(), "30.00", 10);
			mine(event);

			assertRefused(event, 409, "INVALID_STATE");
		}
	}

	@Test
	void aSaleStillOpenCannotBeReopened() {
		fixtures.saleWindow(party.eventId(), now().minus(1, ChronoUnit.HOURS), now().plus(1, ChronoUnit.MINUTES));

		assertRefused(party.eventId(), 409, "SALE_NOT_CLOSED");
	}

	@Test
	void aSaleStillToOpenCannotBeReopened() {
		fixtures.saleWindow(party.eventId(), now().plus(2, ChronoUnit.HOURS), now().plus(4, ChronoUnit.HOURS));

		assertRefused(party.eventId(), 409, "SALE_NOT_CLOSED");
	}

	@Test
	void aSaleJustReopenedCannotBeReopenedAgainUntilItFinishes() {
		close(party.eventId());
		assertThat(reopen(party.eventId())).hasStatusOk();

		assertRefused(party.eventId(), 409, "SALE_NOT_CLOSED");
	}

	// ---------------------------------------------------------------- something left to sell

	private GeneralEvent smallEvent(int capacity) {
		GeneralEvent small = generalEvent(capacity);
		mine(small.eventId());
		return small;
	}

	@Test
	void withEveryPlacePaidThereIsNothingToReopen() {
		GeneralEvent small = smallEvent(2);
		buyPlaces(ana, small.eventId(), small.zoneId(), 2);
		close(small.eventId());

		assertRefused(small.eventId(), 409, "SOLD_OUT");
	}

	@Test
	void placesStillBeingPaidCountAsSold() {
		GeneralEvent small = smallEvent(2);
		buyPlaces(ana, small.eventId(), small.zoneId(), 1);
		Buyer bob = newBuyer();
		payAccepted(bob, reserved(bob, small.eventId(), quantityBody(small.zoneId(), 1)), SILENT_CARD);
		close(small.eventId());

		assertRefused(small.eventId(), 409, "SOLD_OUT");
	}

	@Test
	void aSinglePlaceLeftIsEnough() {
		GeneralEvent small = smallEvent(3);
		buyPlaces(ana, small.eventId(), small.zoneId(), 2);
		close(small.eventId());

		assertThat(reopen(small.eventId())).hasStatusOk();
	}

	@Test
	void placesOnlyHeldAreNotSold() {
		GeneralEvent small = smallEvent(2);
		reserved(ana, small.eventId(), quantityBody(small.zoneId(), 2));
		close(small.eventId());

		assertThat(reopen(small.eventId())).hasStatusOk();
	}

	@Test
	void refundedPlacesAreNotSold() {
		GeneralEvent small = smallEvent(2);
		fixtures.refund(buyPlaces(ana, small.eventId(), small.zoneId(), 2));
		close(small.eventId());

		assertThat(reopen(small.eventId())).hasStatusOk();
	}

	@Test
	void placesOfAFailedOrderAreNotSold() {
		GeneralEvent small = smallEvent(2);
		String reservation = reserved(ana, small.eventId(), quantityBody(small.zoneId(), 2));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		close(small.eventId());

		assertThat(reopen(small.eventId())).hasStatusOk();
	}

	/** Two seats and one general place ({@code floor} receives its zone). Only the general zone has a capacity of its own. */
	private SeatedEvent eventWithSeatsAndOneGeneralPlace(long[] floor) {
		long venue = fixtures.venue("Mixed venue");
		long stalls = fixtures.zone(venue, "Stalls", "SEATED");
		floor[0] = fixtures.zone(venue, "Floor", "GENERAL");
		long[] seats = fixtures.seats(stalls, "A", 2);
		long event = fixtures.approvedEvent(venue, "Mixed", 30);
		fixtures.eventZone(event, stalls, "50.00", null);
		fixtures.eventZone(event, floor[0], "30.00", 1);
		mine(event);
		return new SeatedEvent(venue, event, stalls, seats);
	}

	@Test
	void whatIsLeftIsCountedOverAllTheZones() {
		long[] floor = new long[1];
		SeatedEvent mixed = eventWithSeatsAndOneGeneralPlace(floor);
		buySeats(ana, mixed, 0, 1);
		close(mixed.eventId());
		assertThat(reopen(mixed.eventId())).as("one general place left").hasStatusOk();

		windowStarts(mixed.eventId());
		buyPlaces(newBuyer(), mixed.eventId(), floor[0], 1);
		close(mixed.eventId());

		assertRefused(mixed.eventId(), 409, "SOLD_OUT");
	}

	@Test
	void aSingleSeatLeftIsEnough() {
		long[] floor = new long[1];
		SeatedEvent mixed = eventWithSeatsAndOneGeneralPlace(floor);
		buyPlaces(ana, mixed.eventId(), floor[0], 1);
		buySeats(ana, mixed, 0);
		close(mixed.eventId());

		assertThat(reopen(mixed.eventId())).hasStatusOk();
	}

	// ---------------------------------------------------------------- the dates

	@Test
	void bothDatesAreRequired() {
		close(party.eventId());

		assertRefused(party.eventId(), "{\"saleOpensAt\": \"%s\"}".formatted(opens), 400, "VALIDATION_ERROR");
		assertRefused(party.eventId(), "{\"saleClosesAt\": \"%s\"}".formatted(opens), 400, "VALIDATION_ERROR");
		assertRefused(party.eventId(), "{}", 400, "VALIDATION_ERROR");
	}

	@Test
	void theOpeningMustBeInTheFuture() {
		close(party.eventId());

		assertRefused(party.eventId(), dates(now().minus(1, ChronoUnit.MINUTES), now().plus(2, ChronoUnit.HOURS)),
				409, "SALE_DATE_IN_PAST");
	}

	@Test
	void theClosingMustBeAfterTheOpening() {
		close(party.eventId());

		assertRefused(party.eventId(), dates(opens, opens), 400, "INVALID_DATES");
		assertRefused(party.eventId(), dates(opens, opens.minusSeconds(1)), 400, "INVALID_DATES");
	}

	@Test
	void theClosingMustBeAtLeastOneHourBeforeTheEventStarts() {
		close(party.eventId());
		startsAt(party.eventId(), opens.plus(5, ChronoUnit.HOURS));

		assertRefused(party.eventId(), dates(opens, opens.plus(4, ChronoUnit.HOURS).plusSeconds(1)),
				400, "INVALID_DATES");
		assertThat(reopen(party.eventId(), opens, opens.plus(4, ChronoUnit.HOURS))).hasStatusOk();
	}

	@Test
	void theWindowLastsTwelveHoursAtMost() {
		close(party.eventId());

		assertRefused(party.eventId(), dates(opens, opens.plus(12, ChronoUnit.HOURS).plusSeconds(1)),
				400, "SALE_TOO_LONG");
		assertThat(reopen(party.eventId(), opens, opens.plus(12, ChronoUnit.HOURS))).hasStatusOk();
	}

	// ---------------------------------------------------------------- away from other openings

	private void anotherEventOpeningAt(String status, Instant opening) {
		fixtures.event(party.venueId(), "Other", status, opening.plus(20, ChronoUnit.DAYS), opening,
				opening.plus(2, ChronoUnit.HOURS));
	}

	@Test
	void theOpeningMustBeOneHourAwayFromTheOneOfAnotherApprovedEvent() {
		close(party.eventId());
		anotherEventOpeningAt("APPROVED", opens);
		Duration almostAnHour = Duration.ofMinutes(60).minusSeconds(1);

		for (Instant tooClose : List.of(opens, opens.plus(almostAnHour), opens.minus(almostAnHour))) {
			assertRefused(party.eventId(), dates(tooClose, tooClose.plus(2, ChronoUnit.HOURS)),
					409, "SALE_OPENING_TOO_CLOSE");
		}
	}

	@Test
	void exactlyOneHourAwayIsFine() {
		anotherEventOpeningAt("APPROVED", opens);

		for (Instant opening : List.of(opens.plus(1, ChronoUnit.HOURS), opens.minus(1, ChronoUnit.HOURS))) {
			close(party.eventId());
			assertThat(reopen(party.eventId(), opening, opening.plus(2, ChronoUnit.HOURS))).hasStatusOk();
		}
	}

	@Test
	void theOpeningOfAnEventThatIsNotApprovedDoesNotCount() {
		close(party.eventId());
		anotherEventOpeningAt("IN_REVIEW", opens);

		assertThat(reopen(party.eventId())).hasStatusOk();
	}

	@Test
	void itsOwnPreviousOpeningDoesNotCount() {
		fixtures.saleWindow(party.eventId(), now().minus(20, ChronoUnit.MINUTES), now().minus(5, ChronoUnit.MINUTES));
		Instant soon = now().plus(10, ChronoUnit.MINUTES);

		assertThat(reopen(party.eventId(), soon, soon.plus(2, ChronoUnit.HOURS))).hasStatusOk();
	}

	// ---------------------------------------------------------------- it is the same sale

	@Test
	void seatsSoldInTheFirstWindowStaySold() {
		SeatedEvent show = seatedEvent(3);
		mine(show.eventId());
		buySeats(ana, show, 0);
		close(show.eventId());
		assertThat(reopen(show.eventId())).hasStatusOk();
		windowStarts(show.eventId());
		Buyer bob = newBuyer();

		assertProblem(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 409, "SEATS_UNAVAILABLE");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "FREE").containsEntry(show.seat(2), "FREE");
		buySeats(bob, show, 1);
	}

	@Test
	void generalPlacesSoldInTheFirstWindowStaySold() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 3);
		close(party.eventId());
		assertThat(reopen(party.eventId())).hasStatusOk();
		windowStarts(party.eventId());

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
	}

	@Test
	void thePurchaseLimitCountsWhatWasBoughtInEarlierWindows() {
		fixtures.purchaseLimit(party.eventId(), 4);
		buyPlaces(ana, party.eventId(), party.zoneId(), 3);
		close(party.eventId());
		assertThat(reopen(party.eventId())).hasStatusOk();
		windowStarts(party.eventId());

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 2)), 409, "PURCHASE_LIMIT_EXCEEDED");
		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 1))).hasStatus(201);
	}

	@Test
	void aBuyerWithASessionFromTheFirstWindowBuysNormallyInTheSecond() {
		assertThat(checkout(ana, party.eventId()).getResponse().getStatus()).isBetween(200, 299);
		close(party.eventId());
		assertThat(reopen(party.eventId())).hasStatusOk();
		windowStarts(party.eventId());

		assertThat(checkout(ana, party.eventId()).getResponse().getStatus()).isBetween(200, 299);
		String reservation = idOfCreated(
				reserveWithoutCheckout(ana, party.eventId(), quantityBody(party.zoneId(), 2)));
		String orderId = payAndSettle(ana, reservation);

		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(2).doesNotHaveDuplicates();
	}

	@Test
	void betweenWindowsNothingCanBeBought() {
		assertThat(checkout(ana, party.eventId()).getResponse().getStatus()).isBetween(200, 299);
		String twoPlaces = quantityBody(party.zoneId(), 2);
		close(party.eventId());
		assertProblem(checkout(newBuyer(), party.eventId()), 409, "SALE_CLOSED");
		assertProblem(reserveWithoutCheckout(ana, party.eventId(), twoPlaces), 409, "SALE_CLOSED");

		assertThat(reopen(party.eventId())).hasStatusOk();

		assertProblem(checkout(newBuyer(), party.eventId()), 409, "SALE_NOT_OPEN");
		assertProblem(reserveWithoutCheckout(ana, party.eventId(), twoPlaces), 409, "SALE_NOT_OPEN");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

}
