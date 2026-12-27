package com.tikka.booking;

import java.util.List;

import com.tikka.ApiException;
import com.tikka.booking.EventAvailability.ZoneAvailability;
import com.tikka.catalog.CatalogLookup;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Public: what is free in every zone of an event, for the venue plan. */
@RestController
class EventAvailabilityController {

	private final EventAvailability availability;

	private final CatalogLookup catalog;

	EventAvailabilityController(EventAvailability availability, CatalogLookup catalog) {
		this.availability = availability;
		this.catalog = catalog;
	}

	@GetMapping("/api/events/{eventId}/availability")
	List<ZoneAvailability> availability(@PathVariable long eventId) {
		catalog.approvedEvent(eventId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		return availability.of(eventId);
	}

}
