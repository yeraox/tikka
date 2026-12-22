package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Expiry with short times. The sweep runs once an hour, so everything below must hold even though
 * the cleanup task never gets to run: expiry is decided by the stored instant and the clock.
 */
@SpringBootTest(properties = {
		"tikka.reservation.duration=PT2S",
		"tikka.reservation.extension=PT4S",
		"tikka.reservation.sweep-interval=PT1H" })
class ReservationExpiryTests extends BookingApiTest {

	private static final Duration CLEARLY_EXPIRED = Duration.ofMillis(700);

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(5);
		ana = newBuyer();
		bob = newBuyer();
	}

	@Test
	void aReservationIsStillActiveShortlyAfterItIsCreated() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(view(ana, id)).hasStatusOk();
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	@Test
	void theSeatsOfAnExpiredReservationAreFreeAgain() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(created).hasStatus(201);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
	}

	@Test
	void thePlacesOfAnExpiredGeneralReservationReturnToTheZone() {
		GeneralEvent party = generalEvent(10);
		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		assertThat(created).hasStatus(201);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	@Test
	void anExpiredReservationCanNoLongerBeViewed() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertProblem(view(ana, text(created, "$.id")), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void anExpiredReservationCanNoLongerBeExtended() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertProblem(extend(ana, text(created, "$.id")), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void anExpiredReservationCanNoLongerBeReleased() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertProblem(release(ana, text(created, "$.id")), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void anotherBuyerCanReserveTheSeatsAsSoonAsTheyExpireEvenIfTheSweepHasNotRun() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(created).hasStatus(201);
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(409);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))))
				.hasStatus(201);
	}

	@Test
	void anotherBuyerCanReserveGeneralPlacesAsSoonAsTheyExpireEvenIfTheSweepHasNotRun() {
		GeneralEvent party = generalEvent(3);
		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1))).hasStatus(409);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 3))).hasStatus(201);
	}

	@Test
	void anExpiredReservationIsNotListed() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void anExpiredReservationNoLongerCountsTowardsTheTwoActiveReservations() {
		SeatedEvent second = seatedEvent(3);
		GeneralEvent third = generalEvent(5);
		MvcTestResult first = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		reserved(ana, second.eventId(), seatsBody(second.zoneId(), second.seat(0)));
		assertProblem(reserve(ana, third.eventId(), quantityBody(third.zoneId(), 1)),
				409, "TOO_MANY_ACTIVE_RESERVATIONS");
		waitUntilAfter(expiresAt(first), CLEARLY_EXPIRED);

		assertThat(reserve(ana, third.eventId(), quantityBody(third.zoneId(), 1))).hasStatus(201);
	}

	@Test
	void anExpiredReservationNoLongerBlocksReservingAgainInTheSameEvent() {
		MvcTestResult first = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1))),
				409, "ALREADY_RESERVED_IN_EVENT");
		waitUntilAfter(expiresAt(first), CLEARLY_EXPIRED);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)))).hasStatus(201);
	}

	@Test
	void anExtendedReservationIsStillActiveAfterItsOriginalExpiry() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String id = idOfCreated(created);
		assertThat(extend(ana, id)).hasStatusOk();

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(view(ana, id)).hasStatusOk();
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	@Test
	void anExtendedReservationExpiresAtTheExtendedTime() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String id = idOfCreated(created);
		Instant extendedUntil = expiresAt(extend(ana, id));
		assertThat(extendedUntil).isAfter(expiresAt(created));

		waitUntilAfter(extendedUntil, CLEARLY_EXPIRED);

		assertProblem(view(ana, id), 404, "RESERVATION_NOT_FOUND");
		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

}
