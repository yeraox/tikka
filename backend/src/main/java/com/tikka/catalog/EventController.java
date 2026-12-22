package com.tikka.catalog;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.tikka.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
class EventController {

	private final EventRepository events;

	private final EventZoneRepository eventZones;

	EventController(EventRepository events, EventZoneRepository eventZones) {
		this.events = events;
		this.eventZones = eventZones;
	}

	record VenueView(Long id, String name) {
	}

	record ZoneView(Long id, String name, String type, BigDecimal price) {
	}

	record EventDetail(Long id, String name, Instant startsAt, Instant saleOpensAt, VenueView venue,
			List<ZoneView> zones) {
	}

	record EventSummary(Long id, String name, Instant startsAt, Instant saleOpensAt) {
	}

	@GetMapping
	List<EventSummary> list() {
		return events.findByStatusAndStartsAtAfterOrderByStartsAtAsc("APPROVED", Instant.now()).stream()
				.map(event -> new EventSummary(event.getId(), event.getName(), event.getStartsAt(), event.getSaleOpensAt()))
				.toList();
	}

	@GetMapping("/{id}")
	EventDetail detail(@PathVariable Long id) {
		Event event = events.findWithVenueById(id)
				.filter(e -> "APPROVED".equals(e.getStatus()))
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		List<ZoneView> zones = eventZones.findByEventId(id).stream()
				.map(ez -> new ZoneView(ez.getZone().getId(), ez.getZone().getName(), ez.getZone().getType(), ez.getPrice()))
				.toList();
		Venue venue = event.getVenue();
		return new EventDetail(event.getId(), event.getName(), event.getStartsAt(), event.getSaleOpensAt(),
				new VenueView(venue.getId(), venue.getName()), zones);
	}

}
