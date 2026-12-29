package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 3, 4, 5 and 7, as changed by cases 55, 58, 59 and 62: whoever has a PENDING or PAID order
 * in the event cannot reserve more in it, whatever the limit. Earlier purchases are arranged as order rows.
 */
class PurchaseLimitAtReservationTests extends BookingApiTest {

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	private Buyer bob;

	private long anaId;

	@BeforeEach
	void arrange() {
		show = seatedEvent(6);
		party = generalEvent(20);
		ana = newBuyer();
		bob = newBuyer();
		anaId = fixtures.accountId(ana.email());
	}

	// ---------------------------------------------------------------- case 3

	// Case 3
	@Test
	void aBuyerWhoAlreadyPaidTheMaximumCannotReserveMore() {
		fixtures.purchaseLimit(show.eventId(), 4);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 4, "PAID");

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "ALREADY_PURCHASED_IN_EVENT");
	}

	// Case 3
	@Test
	void theSeatRejectedForAnEarlierPurchaseStaysFreeForOthers() {
		fixtures.purchaseLimit(show.eventId(), 4);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 4, "PAID");

		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	// Case 3
	@Test
	void generalPlacesRejectedForAnEarlierPurchaseAreNotHeld() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 4, "PAID");

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 1)), 409, "ALREADY_PURCHASED_IN_EVENT");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(20);
	}

	// Case 3
	@Test
	void purchasesInAnotherEventDoNotPreventReservingTheWholeLimit() {
		GeneralEvent other = generalEvent(10);
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, other.eventId(), other.zoneId(), 4, "PAID");

		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 4))).hasStatus(201);
	}

	// Case 3
	@Test
	void purchasesOfAnotherBuyerDoNotPreventReservingTheWholeLimit() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(fixtures.accountId(bob.email()), party.eventId(), party.zoneId(), 4, "PAID");

		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 4))).hasStatus(201);
	}

	// ---------------------------------------------------------------- case 4

	// Case 4
	@Test
	void aPendingOrderPreventsReservingMoreThanWouldFitInTheLimit() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 3, "PENDING");

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 2)), 409, "ALREADY_PURCHASED_IN_EVENT");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(20);
	}

	// Case 4
	@Test
	void aPendingOrderPreventsReservingEvenWhatWouldFitInTheLimit() {
		fixtures.purchaseLimit(show.eventId(), 4);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 1, "PENDING");

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))),
				409, "ALREADY_PURCHASED_IN_EVENT");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
	}

	// ---------------------------------------------------------------- case 5

	// Case 5, replaced by 55
	@Test
	void belowTheLimitTheBuyerCannotReserveTheRemainingPlacesEither() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 1, "PAID");

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3)), 409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(20);
	}

	// Case 5, replaced by 55
	@Test
	void belowTheLimitOneMoreThanTheRemainingPlacesIsRejected() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 1, "PAID");

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 4)), 409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(20);
	}

	// Case 5, replaced by 55
	@Test
	void belowTheLimitTheBuyerCannotReserveTheRemainingSeatsNorMore() {
		fixtures.purchaseLimit(show.eventId(), 4);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 2, "PAID");

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2))),
				409, "ALREADY_PURCHASED_IN_EVENT");
		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))),
				409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	// Case 5
	@Test
	void aRefundedOrderDoesNotCountTowardsTheLimit() {
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 4, "REFUNDED");

		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 4))).hasStatus(201);
	}

	// ---------------------------------------------------------------- case 7

	// Case 7
	@Test
	void theBuyerSeesTheLimitWhatTheyHoldAndWhatRemains() {
		fixtures.purchaseLimit(party.eventId(), 6);
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));

		assertThat(purchaseStatus(ana, party.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"purchaseLimit\": 6, \"bought\": 0, \"held\": 2, \"remaining\": 4}");
	}

	// Case 7
	@Test
	void havingBoughtNothingRemainsEvenBelowTheLimit() {
		fixtures.purchaseLimit(show.eventId(), 4);
		fixtures.order(anaId, show.eventId(), show.zoneId(), 1, "PAID");

		assertThat(purchaseStatus(ana, show.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"purchaseLimit\": 4, \"bought\": 1, \"held\": 0, \"remaining\": 0}");
	}

	// Case 7
	@Test
	void aBuyerWithNothingHasTheWholeLimitRemaining() {
		fixtures.purchaseLimit(show.eventId(), 5);

		assertThat(purchaseStatus(ana, show.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"purchaseLimit\": 5, \"bought\": 0, \"held\": 0, \"remaining\": 5}");
	}

	// Case 7
	@Test
	void onlyTheSignedInBuyersOrdersOfThatEventAreCounted() {
		GeneralEvent other = generalEvent(10);
		fixtures.purchaseLimit(party.eventId(), 4);
		fixtures.order(anaId, other.eventId(), other.zoneId(), 3, "PAID");
		fixtures.order(fixtures.accountId(bob.email()), party.eventId(), party.zoneId(), 3, "PAID");
		fixtures.order(anaId, party.eventId(), party.zoneId(), 2, "REFUNDED");
		reserved(newBuyer(), party.eventId(), quantityBody(party.zoneId(), 1));

		assertThat(purchaseStatus(ana, party.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"purchaseLimit\": 4, \"bought\": 0, \"held\": 0, \"remaining\": 4}");
	}

	// Case 7
	@Test
	void theRemainingPlacesNeverGoBelowZero() {
		fixtures.purchaseLimit(party.eventId(), 2);
		fixtures.order(anaId, party.eventId(), party.zoneId(), 3, "PAID");

		assertThat(purchaseStatus(ana, party.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"purchaseLimit\": 2, \"bought\": 3, \"held\": 0, \"remaining\": 0}");
	}

	// Case 7
	@Test
	void withoutASignedInSessionThePurchaseStatusRequiresAuthentication() {
		MvcTestResult anonymous = mvc.perform(mvc.get().uri("/api/me/events/{eventId}/purchase", party.eventId()));

		assertProblem(anonymous, 401, "AUTHENTICATION_REQUIRED");
	}

}
