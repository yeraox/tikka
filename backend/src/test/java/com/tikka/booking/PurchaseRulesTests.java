package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sale opening, purchase limit and the cap on active reservations. */
class PurchaseRulesTests extends BookingApiTest {

	private Buyer ana;

	@BeforeEach
	void arrange() {
		ana = newBuyer();
	}

	// ---------------------------------------------------------------- sale opening

	@Test
	void reservingBeforeTheSaleOpensIsRejected() {
		SeatedEvent show = seatedEventWithSaleOpeningAt(3, Instant.now().plus(2, ChronoUnit.DAYS));

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 409, "SALE_NOT_OPEN");
	}

	@Test
	void reservingBeforeTheSaleOpensHoldsNothing() {
		SeatedEvent show = seatedEventWithSaleOpeningAt(3, Instant.now().plus(2, ChronoUnit.DAYS));

		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void reservingOnceTheSaleHasOpenedIsAccepted() {
		SeatedEvent show = seatedEventWithSaleOpeningAt(3, Instant.now().minus(1, ChronoUnit.MINUTES));

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	// ---------------------------------------------------------------- purchase limit

	@Test
	void askingForMoreSeatsThanTheDefaultLimitOfFourIsRejected() {
		SeatedEvent show = seatedEvent(6);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(),
				show.seat(0), show.seat(1), show.seat(2), show.seat(3), show.seat(4))),
				409, "PURCHASE_LIMIT_EXCEEDED");
	}

	@Test
	void askingForExactlyTheDefaultLimitOfFourSeatsIsAccepted() {
		SeatedEvent show = seatedEvent(6);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(),
				show.seat(0), show.seat(1), show.seat(2), show.seat(3)))).hasStatus(201);
	}

	@Test
	void askingForMoreGeneralPlacesThanTheLimitIsRejected() {
		GeneralEvent party = generalEvent(50);

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 5)),
				409, "PURCHASE_LIMIT_EXCEEDED");
	}

	@Test
	void aRejectionForTheLimitHoldsNothing() {
		SeatedEvent show = seatedEvent(6);

		reserve(ana, show.eventId(), seatsBody(show.zoneId(),
				show.seat(0), show.seat(1), show.seat(2), show.seat(3), show.seat(4)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void eachEventSetsItsOwnLimitAndTheThirdSeatIsRejectedWhenTheLimitIsTwo() {
		SeatedEvent show = seatedEvent(5);
		fixtures.purchaseLimit(show.eventId(), 2);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(),
				show.seat(0), show.seat(1), show.seat(2))), 409, "PURCHASE_LIMIT_EXCEEDED");
	}

	@Test
	void twoSeatsAreAcceptedWhenTheLimitIsTwo() {
		SeatedEvent show = seatedEvent(5);
		fixtures.purchaseLimit(show.eventId(), 2);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))))
				.hasStatus(201);
	}

	@Test
	void aLowLimitInOneEventDoesNotLimitAnotherEvent() {
		SeatedEvent strict = seatedEvent(5);
		fixtures.purchaseLimit(strict.eventId(), 2);
		SeatedEvent usual = seatedEvent(5);

		assertThat(reserve(ana, usual.eventId(), seatsBody(usual.zoneId(),
				usual.seat(0), usual.seat(1), usual.seat(2)))).hasStatus(201);
	}

	// ---------------------------------------------------------------- active reservations

	@Test
	void aSecondReservationInTheSameEventIsRejected() {
		SeatedEvent show = seatedEvent(5);
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1))),
				409, "ALREADY_RESERVED_IN_EVENT");
	}

	@Test
	void theRejectionOfASecondReservationInTheSameEventHoldsNothingMore() {
		SeatedEvent show = seatedEvent(5);
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	@Test
	void aBuyerCanHoldReservationsInTwoDifferentEvents() {
		SeatedEvent first = seatedEvent(3);
		SeatedEvent second = seatedEvent(3);

		assertThat(reserve(ana, first.eventId(), seatsBody(first.zoneId(), first.seat(0)))).hasStatus(201);
		assertThat(reserve(ana, second.eventId(), seatsBody(second.zoneId(), second.seat(0)))).hasStatus(201);
	}

	@Test
	void aThirdActiveReservationInAnotherEventIsRejected() {
		SeatedEvent first = seatedEvent(3);
		SeatedEvent second = seatedEvent(3);
		GeneralEvent third = generalEvent(10);
		reserved(ana, first.eventId(), seatsBody(first.zoneId(), first.seat(0)));
		reserved(ana, second.eventId(), seatsBody(second.zoneId(), second.seat(0)));

		assertProblem(reserve(ana, third.eventId(), quantityBody(third.zoneId(), 1)),
				409, "TOO_MANY_ACTIVE_RESERVATIONS");
	}

	@Test
	void aReleasedReservationNoLongerCountsTowardsTheTwoActiveReservations() {
		SeatedEvent first = seatedEvent(3);
		SeatedEvent second = seatedEvent(3);
		GeneralEvent third = generalEvent(10);
		String firstReservation = reserved(ana, first.eventId(), seatsBody(first.zoneId(), first.seat(0)));
		reserved(ana, second.eventId(), seatsBody(second.zoneId(), second.seat(0)));
		assertThat(release(ana, firstReservation)).hasStatus(204);

		assertThat(reserve(ana, third.eventId(), quantityBody(third.zoneId(), 1))).hasStatus(201);
	}

	@Test
	void aReleasedReservationNoLongerBlocksReservingAgainInTheSameEvent() {
		SeatedEvent show = seatedEvent(3);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(release(ana, reservation)).hasStatus(204);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)))).hasStatus(201);
	}

	@Test
	void activeReservationsAreCountedPerAccount() {
		SeatedEvent first = seatedEvent(3);
		SeatedEvent second = seatedEvent(3);
		SeatedEvent third = seatedEvent(3);
		reserved(ana, first.eventId(), seatsBody(first.zoneId(), first.seat(0)));
		reserved(ana, second.eventId(), seatsBody(second.zoneId(), second.seat(0)));

		assertThat(reserve(newBuyer(), third.eventId(), seatsBody(third.zoneId(), third.seat(0)))).hasStatus(201);
	}

}
