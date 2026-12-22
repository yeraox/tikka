package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Reserving seats of a numbered zone. */
class SeatedReservationTests extends BookingApiTest {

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
	void reservingFreeSeatsReturnsTheReservationWithItsSeats() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		assertThat(created).hasStatus(201).bodyJson().isLenientlyEqualTo("""
				{"eventId": %d, "zoneId": %d, "seatIds": [%d, %d], "quantity": 2, "extended": false}"""
				.formatted(show.eventId(), show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(text(created, "$.id")).isNotBlank();
	}

	@Test
	void reservationExpiresTenMinutesAfterItIsCreated() {
		Instant before = Instant.now();

		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		Instant after = Instant.now();
		assertThat(expiresAt(created)).isBetween(
				before.plus(Duration.ofMinutes(10)).minusSeconds(30),
				after.plus(Duration.ofMinutes(10)).plusSeconds(30));
	}

	@Test
	void seatsOfAReservationAreHeldForEveryoneElse() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactlyInAnyOrder(show.seat(0), show.seat(1));
	}

	@Test
	void seatsNobodyReservedStayFree() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		Map<Long, String> statuses = seatStatuses(show.eventId(), show.zoneId());

		assertThat(statuses).containsEntry(show.seat(2), "FREE").containsEntry(show.seat(4), "FREE");
	}

	@Test
	void seatsHeldInOneEventAreStillFreeInAnotherEventOfTheSameVenue() {
		SeatedEvent otherNight = anotherEventInTheSameVenue(show);
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(heldSeats(otherNight.eventId(), otherNight.zoneId())).isEmpty();
		assertThat(reserve(bob, otherNight.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	@Test
	void reservingASeatAnotherBuyerHoldsIsRejectedWithTheSeatListedAsUnavailable() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		MvcTestResult rejected = reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		assertProblem(rejected, 409, "SEATS_UNAVAILABLE");
		assertThat(longs(rejected, "$.unavailableSeatIds")).containsExactly(show.seat(1));
	}

	@Test
	void reservingASeatAnotherBuyerHoldsDoesNotHoldTheOtherRequestedSeats() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))))
				.hasStatus(409);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(1));
		assertThat(myReservations(bob)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

}
