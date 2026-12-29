package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** A number with a fractional part is refused: it is never rounded or cut into a number the buyer did not send. */
class FractionalNumbersTests extends BookingApiTest {

	private static final int PLACES = 10;

	private static final int SEATS = 5;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		ana = newBuyer();
	}

	@Test
	void aQuantityWithDecimalsIsRefusedAndReservesNothing() {
		GeneralEvent party = generalEvent(PLACES);

		assertRefusedInGeneralZone(party, "{\"zoneId\": %d, \"quantity\": 2.9}".formatted(party.zoneId()));
	}

	@Test
	void aQuantityBelowOneIsRefusedAndReservesNothing() {
		GeneralEvent party = generalEvent(PLACES);

		assertRefusedInGeneralZone(party, "{\"zoneId\": %d, \"quantity\": 0.5}".formatted(party.zoneId()));
	}

	@Test
	void aGeneralZoneIdWithDecimalsIsRefusedAndReservesNothing() {
		GeneralEvent party = generalEvent(PLACES);

		assertRefusedInGeneralZone(party, "{\"zoneId\": %d.5, \"quantity\": 2}".formatted(party.zoneId()));
	}

	// The seats on both sides exist, so neither cutting nor rounding the id can go unnoticed.
	@Test
	void aSeatIdWithDecimalsIsRefusedAndReservesNothing() {
		SeatedEvent show = seatedEvent(SEATS);

		assertRefusedInSeatedZone(show,
				"{\"zoneId\": %d, \"seatIds\": [%d.5]}".formatted(show.zoneId(), show.seat(1)));
	}

	@Test
	void oneSeatIdWithDecimalsAmongWholeOnesRefusesTheWholeSelection() {
		SeatedEvent show = seatedEvent(SEATS);

		assertRefusedInSeatedZone(show,
				"{\"zoneId\": %d, \"seatIds\": [%d, %d.5]}".formatted(show.zoneId(), show.seat(0), show.seat(1)));
	}

	@Test
	void aSeatedZoneIdWithDecimalsIsRefusedAndReservesNothing() {
		SeatedEvent show = seatedEvent(SEATS);

		assertRefusedInSeatedZone(show,
				"{\"zoneId\": %d.5, \"seatIds\": [%d]}".formatted(show.zoneId(), show.seat(0)));
	}

	@Test
	void afterARefusedQuantityTheSameBuyerCanReserveWithAWholeNumber() {
		GeneralEvent party = generalEvent(PLACES);
		assertRefused(reserve(ana, party.eventId(),
				"{\"zoneId\": %d, \"quantity\": 2.9}".formatted(party.zoneId())));

		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 2))).hasStatus(201);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(PLACES - 2);
	}

	@Test
	void afterARefusedSeatTheSameBuyerCanReserveThatSeatWithItsWholeId() {
		SeatedEvent show = seatedEvent(SEATS);
		assertRefused(reserve(ana, show.eventId(),
				"{\"zoneId\": %d, \"seatIds\": [%d.5]}".formatted(show.zoneId(), show.seat(1))));

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)))).hasStatus(201);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(1));
	}

	private void assertRefusedInGeneralZone(GeneralEvent party, String body) {
		assertThat(availablePlaces(party.eventId(), party.zoneId())).as("available before").isEqualTo(PLACES);

		assertRefused(reserve(ana, party.eventId(), body));

		assertNothingReserved();
		assertThat(availablePlaces(party.eventId(), party.zoneId())).as("available after").isEqualTo(PLACES);
	}

	private void assertRefusedInSeatedZone(SeatedEvent show, String body) {
		assertThat(availablePlaces(show.eventId(), show.zoneId())).as("available before").isEqualTo(SEATS);

		assertRefused(reserve(ana, show.eventId(), body));

		assertNothingReserved();
		assertThat(availablePlaces(show.eventId(), show.zoneId())).as("available after").isEqualTo(SEATS);
	}

	/** The specification asks for a code, but does not say which one. */
	private void assertRefused(MvcTestResult result) {
		assertThat(result).hasStatus(400).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
		assertThat(result).bodyJson().extractingPath("$.code").asString().isNotBlank();
	}

	private void assertNothingReserved() {
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

}
