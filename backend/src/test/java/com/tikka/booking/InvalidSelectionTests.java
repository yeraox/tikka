package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Selections that make no sense are rejected before anything is held. */
class InvalidSelectionTests extends BookingApiTest {

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(5);
		ana = newBuyer();
	}

	@Test
	void seatsOfAnotherZoneOfTheSameEventAreRejected() {
		long balcony = fixtures.zone(show.venueId(), "Balcony", "SEATED");
		long[] balconySeats = fixtures.seats(balcony, "B", 3);
		fixtures.eventZone(show.eventId(), balcony, "30.00", 3);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), balconySeats[0])),
				400, "INVALID_SELECTION");
	}

	@Test
	void seatsOfAnotherEventsVenueAreRejected() {
		SeatedEvent elsewhere = seatedEvent(3);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), elsewhere.seat(0))),
				400, "INVALID_SELECTION");
	}

	@Test
	void aZoneThatDoesNotBelongToTheEventIsRejected() {
		SeatedEvent elsewhere = seatedEvent(3);

		assertProblem(reserve(ana, show.eventId(), seatsBody(elsewhere.zoneId(), elsewhere.seat(0))),
				400, "INVALID_SELECTION");
	}

	@Test
	void seatsThatDoNotExistAreRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), 987654321L)),
				400, "INVALID_SELECTION");
	}

	@Test
	void repeatedSeatsAreRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(0))),
				400, "INVALID_SELECTION");
	}

	// Case 94
	@Test
	void seventyThousandSeatsAreRejectedAndHoldNothing() {
		long[] seats = LongStream.range(0, 70_000).map(offset -> show.seat(0) + offset).toArray();

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), seats)), 400, "INVALID_SELECTION");

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void anEmptySeatListIsRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId())), 400, "INVALID_SELECTION");
	}

	@Test
	void mixingSeatsWithAQuantityInANumberedZoneIsRejected() {
		String mixed = "{\"zoneId\": %d, \"seatIds\": [%d], \"quantity\": 1}".formatted(show.zoneId(), show.seat(0));

		assertProblem(reserve(ana, show.eventId(), mixed), 400, "INVALID_SELECTION");
	}

	@Test
	void mixingSeatsWithAQuantityInAGeneralZoneIsRejected() {
		GeneralEvent party = generalEvent(10);
		String mixed = "{\"zoneId\": %d, \"seatIds\": [%d], \"quantity\": 1}".formatted(party.zoneId(), show.seat(0));

		assertProblem(reserve(ana, party.eventId(), mixed), 400, "INVALID_SELECTION");
	}

	@Test
	void aQuantityOfZeroIsRejected() {
		GeneralEvent party = generalEvent(10);

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 0)), 400, "INVALID_SELECTION");
	}

	@Test
	void aNegativeQuantityIsRejected() {
		GeneralEvent party = generalEvent(10);

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), -2)), 400, "INVALID_SELECTION");
	}

	@Test
	void aNumberedZoneRequestedWithoutSeatsIsRejected() {
		assertThat(reserve(ana, show.eventId(), quantityBody(show.zoneId(), 2))).hasStatus(400);
	}

	@Test
	void aGeneralZoneRequestedWithSeatsAndNoQuantityIsRejected() {
		GeneralEvent party = generalEvent(10);

		assertThat(reserve(ana, party.eventId(), seatsBody(party.zoneId(), show.seat(0)))).hasStatus(400);
	}

	@Test
	void aRejectedSelectionHoldsNothing() {
		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(0)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

}
