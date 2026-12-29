package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 55 to 60, 62 and 63: an account buys once per event. Having bought means a PENDING or
 * PAID order in it. Case 61 (a reopened sale) is in {@code ReopenSaleTests} and the rule of PostgreSQL in
 * {@link SinglePurchaseConstraintTests}.
 */
class SinglePurchaseTests extends OrderApiTest {

	private static final String ALREADY_PURCHASED = "ALREADY_PURCHASED_IN_EVENT";

	/** One event with stalls (6 seats) and floor (20 places). The limit per person is 4. */
	private SeatedEvent show;

	private long floor;

	private Buyer ana;

	private Buyer bob;

	private long anaId;

	@BeforeEach
	void arrange() {
		show = seatedEvent(6);
		floor = fixtures.zone(show.venueId(), "Floor", "GENERAL");
		fixtures.eventZone(show.eventId(), floor, "30.00", 20);
		fixtures.purchaseLimit(show.eventId(), 4);
		ana = newBuyer();
		bob = newBuyer();
		anaId = fixtures.accountId(ana.email());
	}

	private String seats(int... positions) {
		return seatsBody(show.zoneId(), IntStream.of(positions).mapToLong(show::seat).toArray());
	}

	private MvcTestResult reserveSeats(Buyer buyer, int... positions) {
		return reserve(buyer, show.eventId(), seats(positions));
	}

	private MvcTestResult reservePlaces(Buyer buyer, int quantity) {
		return reserve(buyer, show.eventId(), quantityBody(floor, quantity));
	}

	private String buyFloorPlaces(Buyer buyer, int quantity) {
		return payAndSettle(buyer, idOfCreated(reservePlaces(buyer, quantity)));
	}

	private void assertSessionOpens(MvcTestResult opened) {
		assertThat(opened.getResponse().getStatus()).isBetween(200, 299);
	}

	private void assertPurchase(int bought, int held, int remaining) {
		assertThat(purchaseStatus(ana, show.eventId())).hasStatusOk().bodyJson().isLenientlyEqualTo(
				"{\"purchaseLimit\": 4, \"bought\": %d, \"held\": %d, \"remaining\": %d}"
						.formatted(bought, held, remaining));
	}

	// ---------------------------------------------------------------- once bought, nothing more

	// Case 55
	@Test
	void afterBuyingOneSeatOfFourAnotherSeatCannotBeReservedAndStaysFree() {
		buySeats(ana, show, 0);

		assertProblem(reserveSeats(ana, 1), 409, ALREADY_PURCHASED);

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(1), "FREE");
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(reserveSeats(bob, 1)).hasStatus(201);
	}

	// Case 55
	@Test
	void afterBuyingOneGeneralPlaceOfFourAnotherOneCannotBeReservedAndNoneIsHeld() {
		buyFloorPlaces(ana, 1);

		assertProblem(reservePlaces(ana, 1), 409, ALREADY_PURCHASED);

		assertThat(availablePlaces(show.eventId(), floor)).isEqualTo(19);
	}

	// Case 55
	@Test
	void afterRedisIsEmptiedWhoBoughtStillCannotReserve() {
		buySeats(ana, show, 0);
		emptyRedis();

		assertProblem(reserveSeats(login(ana), 1), 409, ALREADY_PURCHASED);

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	// Case 55
	@Test
	void tenSimultaneousReservationsOfWhoAlreadyPaidAllFailAndHoldNothing() {
		// The purchase is arranged as a row so that it spends none of the ten attempts per minute.
		fixtures.order(anaId, show.eventId(), show.zoneId(), 1, "PAID");
		List<MockMvcRequestBuilder> requests = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			requests.add(reserveRequest(ana, show.eventId(), quantityBody(floor, 1)));
		}

		List<MvcTestResult> results = performSimultaneously(requests);

		assertThat(results).allSatisfy(result -> assertProblem(result, 409, ALREADY_PURCHASED));
		assertThat(availablePlaces(show.eventId(), floor)).isEqualTo(20);
	}

	// Case 56
	@Test
	void afterBuyingInOneZoneNothingCanBeReservedInAnotherZoneOfTheEvent() {
		buySeats(ana, show, 0);

		assertProblem(reservePlaces(ana, 1), 409, ALREADY_PURCHASED);

		assertThat(availablePlaces(show.eventId(), floor)).isEqualTo(20);
	}

	// Case 57
	@Test
	void afterBuyingAPurchaseSessionCannotBeOpened() {
		buySeats(ana, show, 0);

		assertProblem(checkout(ana, show.eventId()), 409, ALREADY_PURCHASED);
		assertSessionOpens(checkout(bob, show.eventId()));
	}

	// ---------------------------------------------------------------- a payment in progress

	// Case 58
	@Test
	void whileAPaymentIsInProgressAPurchaseSessionCannotBeOpened() {
		payAccepted(ana, idOfCreated(reserveSeats(ana, 0)), SILENT_CARD);

		assertProblem(checkout(ana, show.eventId()), 409, ALREADY_PURCHASED);
	}

	// Case 58
	@Test
	void whileTheReservationIsBeingPaidAnotherOneIsRejectedAsAlreadyReserved() {
		payAccepted(ana, idOfCreated(reserveSeats(ana, 0)), SILENT_CARD);

		assertProblem(reserveSeats(ana, 1), 409, "ALREADY_RESERVED_IN_EVENT");

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	// Case 58
	@Test
	void aPendingOrderWhoseReservationIsGoneAlsoCountsAsHavingBought() {
		fixtures.order(anaId, show.eventId(), show.zoneId(), 1, "PENDING");

		assertProblem(checkout(ana, show.eventId()), 409, ALREADY_PURCHASED);
		assertProblem(reserveSeats(ana, 1), 409, ALREADY_PURCHASED);

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	// ---------------------------------------------------------------- orders that do not count

	// Case 59
	@ParameterizedTest
	@ValueSource(strings = { "FAILED", "EXPIRED", "REFUNDED" })
	void anOrderThatDidNotEndInAPurchaseLeavesTheWholeLimit(String status) {
		fixtures.order(anaId, show.eventId(), floor, 4, status);
		assertPurchase(0, 0, 4);
		assertSessionOpens(checkout(ana, show.eventId()));

		buyFloorPlaces(ana, 4);

		assertThat(ticketCodes(ana)).hasSize(4);
	}

	// Case 59
	@Test
	void afterARejectedPaymentTheWholeLimitCanBeBought() {
		String reservation = idOfCreated(reserveSeats(ana, 0));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		// The second rejection gives the seat back.
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		assertSessionOpens(checkout(ana, show.eventId()));

		buySeats(ana, show, 0, 1, 2, 3);

		assertThat(ticketCodes(ana)).hasSize(4);
	}

	// Case 60
	@Test
	void havingBoughtInOneEventDoesNotPreventBuyingInAnother() {
		SeatedEvent other = anotherEventInTheSameVenue(show);
		buySeats(ana, show, 0);

		assertSessionOpens(checkout(ana, other.eventId()));
		buySeats(ana, other, 0, 1);

		assertThat(ticketCodes(ana)).hasSize(3);
	}

	// ---------------------------------------------------------------- what remains

	// Case 62
	@Test
	void onceSomethingIsBoughtNothingRemains() {
		buySeats(ana, show, 0);

		assertPurchase(1, 0, 0);
	}

	// Case 62
	@Test
	void withoutHavingBoughtWhatRemainsIsTheLimitMinusWhatIsHeld() {
		assertPurchase(0, 0, 4);

		reserveSeats(ana, 0);

		assertPurchase(0, 1, 3);
	}

	// ---------------------------------------------------------------- paying when PostgreSQL already has a purchase

	private int orders() {
		return jdbc.queryForObject("SELECT count(*) FROM orders WHERE account_id = ? AND event_id = ?", Integer.class,
				anaId, show.eventId());
	}

	// Case 63
	@ParameterizedTest
	@ValueSource(strings = { "PAID", "PENDING" })
	void payingSeatsWhenThereIsAlreadyAPurchaseIsRejectedAndFreesThem(String status) {
		String reservation = idOfCreated(reserveSeats(ana, 0, 1));
		// Redis does not know about this purchase: it is arranged directly in PostgreSQL, in the other zone.
		fixtures.order(anaId, show.eventId(), floor, 1, status);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, ALREADY_PURCHASED);

		assertThat(orders()).as("orders of the account in the event").isEqualTo(1);
		assertReservationGone(ana, reservation);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
		assertThat(reserveSeats(bob, 0, 1)).hasStatus(201);
	}

	// Case 63
	@Test
	void payingGeneralPlacesWhenThereIsAlreadyAPurchaseIsRejectedAndFreesThem() {
		String reservation = idOfCreated(reservePlaces(ana, 3));
		assertThat(availablePlaces(show.eventId(), floor)).isEqualTo(17);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 1, "PAID");

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, ALREADY_PURCHASED);

		assertThat(orders()).as("orders of the account in the event").isEqualTo(1);
		assertReservationGone(ana, reservation);
		assertThat(availablePlaces(show.eventId(), floor)).isEqualTo(20);
	}

}
