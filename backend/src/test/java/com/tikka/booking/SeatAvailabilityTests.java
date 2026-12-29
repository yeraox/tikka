package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** What any visitor can see about the seats and places of a zone. */
class SeatAvailabilityTests extends BookingApiTest {

	@Test
	void theSeatListShowsEachSeatWithRowNumberPositionAccessibilityCompanionAndStatus() {
		long venue = fixtures.venue("Teatro");
		long zone = fixtures.zone(venue, "Patio", "SEATED");
		long[] pair = fixtures.accessibleSeatWithCompanion(zone, "A", 1);
		long plain = fixtures.seat(zone, "B", 7, 12.5, 30.0);
		SeatedEvent show = openSale(venue, zone, new long[] { pair[0], pair[1], plain });

		MvcTestResult seats = seatList(show.eventId(), show.zoneId());

		assertThat(seats).hasStatusOk();
		Map<String, Object> seat = seatById(seats, plain);
		assertThat(seat).containsEntry("row", "B").containsEntry("number", 7).containsEntry("x", 12.5)
				.containsEntry("y", 30.0).containsEntry("accessible", false).containsEntry("status", "FREE");
		assertThat(seat).containsKey("companionSeatId");
		assertThat(seat.get("companionSeatId")).isNull();
	}

	// Phase 11, case 82
	@Test
	void theSeatListSaysTheBlockOfEachSeatSoTheAisleIsKnown() {
		SeatedEvent show = seatedEvent(4);
		fixtures.aisleAfter(show.zoneId(), "A", 3);

		MvcTestResult seats = seatList(show.eventId(), show.zoneId());

		assertThat(seatById(seats, show.seat(0))).containsEntry("block", 1);
		assertThat(seatById(seats, show.seat(2))).containsEntry("block", 1);
		assertThat(seatById(seats, show.seat(3))).containsEntry("block", 2);
	}

	@Test
	void anAccessibleSeatIsListedAsAccessibleWithItsCompanionSeat() {
		long venue = fixtures.venue("Teatro");
		long zone = fixtures.zone(venue, "Patio", "SEATED");
		long[] pair = fixtures.accessibleSeatWithCompanion(zone, "A", 1);
		SeatedEvent show = openSale(venue, zone, pair);

		Map<String, Object> accessible = seatById(seatList(show.eventId(), show.zoneId()), pair[0]);
		Map<String, Object> companion = seatById(seatList(show.eventId(), show.zoneId()), pair[1]);

		assertThat(accessible).containsEntry("accessible", true);
		assertThat(((Number) accessible.get("companionSeatId")).longValue()).isEqualTo(pair[1]);
		assertThat(companion).containsEntry("accessible", false);
		assertThat(companion.get("companionSeatId")).isNull();
	}

	@Test
	void theSeatListContainsEverySeatOfTheZoneAndNothingElse() {
		SeatedEvent show = seatedEvent(4);
		seatedEvent(6); // seats of another zone and venue must not leak in

		MvcTestResult seats = seatList(show.eventId(), show.zoneId());

		assertThat(seats).hasStatusOk();
		assertThat(longs(seats, "$[*].id")).containsExactlyInAnyOrder(
				show.seat(0), show.seat(1), show.seat(2), show.seat(3));
	}

	@Test
	void theSeatListShowsHeldSeatsAsHeldAndTheRestAsFree() {
		SeatedEvent show = seatedEvent(3);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		assertThat(seatStatuses(show.eventId(), show.zoneId()))
				.containsEntry(show.seat(0), "FREE").containsEntry(show.seat(1), "HELD")
				.containsEntry(show.seat(2), "FREE");
	}

	@Test
	void theSeatListIsPublic() {
		SeatedEvent show = seatedEvent(2);

		assertThat(seatList(show.eventId(), show.zoneId())).hasStatusOk();
	}

	@Test
	void aGeneralZoneShowsItsCapacityAndAllPlacesAvailable() {
		GeneralEvent party = generalEvent(120);

		assertThat(availability(party.eventId(), party.zoneId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"capacity\": 120, \"available\": 120}");
	}

	@Test
	void aGeneralZoneShowsTheReservedPlacesAsNoLongerAvailable() {
		GeneralEvent party = generalEvent(120);
		reserved(newBuyer(), party.eventId(), quantityBody(party.zoneId(), 3));

		assertThat(availability(party.eventId(), party.zoneId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"capacity\": 120, \"available\": 117}");
	}

	@Test
	void aNumberedZoneShowsItsSeatCountAsCapacityAndItsFreeSeatsAsAvailable() {
		SeatedEvent show = seatedEvent(5);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		assertThat(availability(show.eventId(), show.zoneId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"capacity\": 5, \"available\": 3}");
	}

	@Test
	void aNumberedZoneCountsOnlyHeldSeatsAgainstAvailabilityAndIgnoresTheEventZoneCapacity() {
		long venue = fixtures.venue("Teatro");
		long zone = fixtures.zone(venue, "Patio", "SEATED");
		long[] seats = fixtures.seats(zone, "A", 6);
		long event = fixtures.approvedEvent(venue, "Show", 30);
		fixtures.eventZone(event, zone, "20.00", 100); // must be ignored: capacity is the seat count
		reserved(newBuyer(), event, seatsBody(zone, seats[0], seats[1], seats[2]));

		assertThat(availability(event, zone)).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"capacity\": 6, \"available\": 3}");
	}

	@Test
	void aNumberedZoneGetsItsSeatsBackInAvailabilityAfterTheyAreReleased() {
		SeatedEvent show = seatedEvent(5);
		Buyer ana = newBuyer();
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2)));
		assertThat(availablePlaces(show.eventId(), show.zoneId())).isEqualTo(2);

		assertThat(release(ana, id)).hasStatus(204);

		assertThat(availability(show.eventId(), show.zoneId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"capacity\": 5, \"available\": 5}");
	}

	@Test
	void availabilityIsPublic() {
		GeneralEvent party = generalEvent(10);

		assertThat(availability(party.eventId(), party.zoneId())).hasStatusOk();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> seatById(MvcTestResult seats, long id) {
		assertThat(seats).hasStatusOk();
		List<Map<String, Object>> list = com.jayway.jsonpath.JsonPath.read(body(seats), "$");
		return list.stream().filter(seat -> ((Number) seat.get("id")).longValue() == id).findFirst()
				.orElseThrow(() -> new AssertionError("seat " + id + " is not in the list"));
	}

}
