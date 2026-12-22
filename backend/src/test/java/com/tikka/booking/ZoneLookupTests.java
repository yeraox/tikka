package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the public seat list and availability answer when the event or zone is not one that is sold. */
class ZoneLookupTests extends BookingApiTest {

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
	}

	private long notApprovedEventWithTheSameZone() {
		Instant inAMonth = Instant.now().plus(30, ChronoUnit.DAYS);
		long draft = fixtures.event(show.venueId(), "Draft", "DRAFT", inAMonth, Instant.now().minus(1, ChronoUnit.DAYS));
		fixtures.eventZone(draft, show.zoneId(), "50.00", 3);
		return draft;
	}

	@Test
	void availabilityOfAZoneNotSoldInTheEventIsNotFound() {
		long unsold = fixtures.zone(show.venueId(), "Balcony", "SEATED");
		fixtures.seats(unsold, "B", 2);

		assertProblem(availability(show.eventId(), unsold), 404, "ZONE_NOT_FOUND");
	}

	@Test
	void availabilityOfAZoneOfAnotherEventIsNotFound() {
		SeatedEvent elsewhere = seatedEvent(3);

		assertProblem(availability(show.eventId(), elsewhere.zoneId()), 404, "ZONE_NOT_FOUND");
	}

	@Test
	void theSeatListOfAZoneNotSoldInTheEventIsNotFound() {
		long unsold = fixtures.zone(show.venueId(), "Balcony", "SEATED");
		fixtures.seats(unsold, "B", 2);

		assertProblem(seatList(show.eventId(), unsold), 404, "ZONE_NOT_FOUND");
	}

	@Test
	void theSeatListOfAZoneOfAnotherEventIsNotFound() {
		SeatedEvent elsewhere = seatedEvent(3);

		assertProblem(seatList(show.eventId(), elsewhere.zoneId()), 404, "ZONE_NOT_FOUND");
	}

	@Test
	void theSeatListOfAGeneralZoneIsNotFound() {
		GeneralEvent party = generalEvent(10);

		assertProblem(seatList(party.eventId(), party.zoneId()), 404, "ZONE_NOT_FOUND");
	}

	@Test
	void availabilityOfAnUnknownEventIsNotFound() {
		assertProblem(availability(987654321L, show.zoneId()), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void theSeatListOfAnUnknownEventIsNotFound() {
		assertProblem(seatList(987654321L, show.zoneId()), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void availabilityOfAnEventThatIsNotApprovedIsNotFound() {
		assertProblem(availability(notApprovedEventWithTheSameZone(), show.zoneId()), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void theSeatListOfAnEventThatIsNotApprovedIsNotFound() {
		assertProblem(seatList(notApprovedEventWithTheSameZone(), show.zoneId()), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void availabilityOfASoldZoneStillAnswersOk() {
		assertThat(availability(show.eventId(), show.zoneId())).hasStatusOk();
	}

}
