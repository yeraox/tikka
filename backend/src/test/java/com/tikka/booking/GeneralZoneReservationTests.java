package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Reserving places of a general-admission zone, limited by its capacity. */
class GeneralZoneReservationTests extends BookingApiTest {

	private GeneralEvent party;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		party = generalEvent(4);
		ana = newBuyer();
		bob = newBuyer();
	}

	@Test
	void reservingThreePlacesReturnsAReservationWithoutSeats() {
		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		assertThat(created).hasStatus(201).bodyJson().isLenientlyEqualTo("""
				{"eventId": %d, "zoneId": %d, "seatIds": [], "quantity": 3, "extended": false}"""
				.formatted(party.eventId(), party.zoneId()));
	}

	@Test
	void reservingThreePlacesLowersTheAvailablePlacesByThree() {
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(4);

		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(1);
	}

	@Test
	void askingForMorePlacesThanAreAvailableIsRejectedAsZoneFull() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		assertProblem(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 2)), 409, "ZONE_FULL");
	}

	@Test
	void aZoneFullRejectionReservesNoPlacesAtAll() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 2))).hasStatus(409);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(1);
		assertThat(myReservations(bob)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void askingForExactlyTheRemainingPlacesSucceeds() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1))).hasStatus(201);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isZero();
	}

	@Test
	void aFullZoneRejectsAnyFurtherReservation() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 4));

		assertProblem(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1)), 409, "ZONE_FULL");
	}

}
