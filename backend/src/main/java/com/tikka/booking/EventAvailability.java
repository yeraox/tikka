package com.tikka.booking;

import java.util.List;

import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventZoneInfo;
import org.springframework.stereotype.Component;

/** What is free in each zone of an event right now: what other modules may ask for a whole event. */
@Component
public class EventAvailability {

	public record ZoneAvailability(long zoneId, int capacity, int available) {
	}

	private final ZoneOccupancy occupancy;

	private final CatalogLookup catalog;

	EventAvailability(ZoneOccupancy occupancy, CatalogLookup catalog) {
		this.occupancy = occupancy;
		this.catalog = catalog;
	}

	/** Answers 503 {@code RESERVATIONS_UNAVAILABLE} when Redis cannot be reached. */
	public List<ZoneAvailability> of(long eventId) {
		return catalog.zonesOfEvent(eventId).stream().map(zone -> of(eventId, zone)).toList();
	}

	private ZoneAvailability of(long eventId, EventZoneInfo zone) {
		ZoneOccupancy.Taken taken = occupancy.of(eventId, zone.zoneId());
		if (zone.seated()) {
			// What is taken comes for the whole event: only this zone's own seats count here.
			List<Long> seats = catalog.seatIdsOfZone(zone.zoneId());
			int free = (int) seats.stream().filter(seat -> !taken.seatIds().contains(seat)).count();
			return new ZoneAvailability(zone.zoneId(), seats.size(), free);
		}
		int capacity = zone.capacity() != null ? zone.capacity() : 0;
		return new ZoneAvailability(zone.zoneId(), capacity,
				Math.max(0, capacity - taken.heldPlaces() - taken.soldPlaces()));
	}

}
