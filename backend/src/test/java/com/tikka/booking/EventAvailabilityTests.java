package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, case 9: the free places of every zone of an event in one request. */
class EventAvailabilityTests extends BookingApiTest {

	@Test
	void givesTheFreePlacesOfEachZone() {
		SeatedEvent show = seatedEvent(5);
		long floor = fixtures.zone(show.venueId(), "Pista", "GENERAL");
		fixtures.eventZone(show.eventId(), floor, "20.00", 100);
		Buyer ana = newBuyer();
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		Buyer bob = newBuyer();
		reserved(bob, show.eventId(), quantityBody(floor, 3));

		MvcTestResult result = mvc.get().uri("/api/events/{id}/availability", show.eventId()).exchange();

		assertThat(result).hasStatusOk();
		assertThat(longs(result, "$[*].zoneId")).containsExactly(show.zoneId(), floor);
		assertThat(this.<Integer>ints(result, "$[*].capacity")).containsExactly(5, 100);
		assertThat(this.<Integer>ints(result, "$[*].available")).containsExactly(3, 97);
	}

	@SuppressWarnings("unchecked")
	private <T> List<T> ints(MvcTestResult result, String path) {
		return (List<T>) com.jayway.jsonpath.JsonPath.read(body(result), path);
	}

}
