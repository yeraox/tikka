package com.tikka.booking;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.SeatInfo;
import com.tikka.catalog.CatalogLookup.ZoneInfo;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: what is free in a zone. */
@RestController
@RequestMapping("/api/events/{eventId}/zones/{zoneId}")
class AvailabilityController {

	record SeatView(long id, String row, int number, int block, double x, double y, boolean accessible, Long companionSeatId,
			String status) {
	}

	record Availability(int capacity, int available) {
	}

	private final RedisReservations store;

	private final CatalogLookup catalog;

	AvailabilityController(RedisReservations store, CatalogLookup catalog) {
		this.store = store;
		this.catalog = catalog;
	}

	@GetMapping("/seats")
	List<SeatView> seats(@PathVariable long eventId, @PathVariable long zoneId) {
		ZoneInfo zone = zone(eventId, zoneId);
		if (!zone.seated()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "ZONE_NOT_FOUND");
		}
		RedisReservations.ZoneState state = store.zoneState(eventId, zoneId);
		Set<Long> held = new HashSet<>(state.heldSeats());
		Set<Long> sold = new HashSet<>(state.soldSeats());
		return catalog.seatsOfZone(zoneId).stream()
				.map(seat -> new SeatView(seat.id(), seat.row(), seat.number(), seat.block(), seat.x(), seat.y(), seat.accessible(),
						seat.companionSeatId(), sold.contains(seat.id()) ? "SOLD" : held.contains(seat.id()) ? "HELD" : "FREE"))
				.toList();
	}

	@GetMapping("/availability")
	Availability availability(@PathVariable long eventId, @PathVariable long zoneId) {
		ZoneInfo zone = zone(eventId, zoneId);
		RedisReservations.ZoneState state = store.zoneState(eventId, zoneId);
		if (zone.seated()) {
			List<SeatInfo> seats = catalog.seatsOfZone(zoneId);
			Set<Long> taken = new HashSet<>(state.heldSeats());
			taken.addAll(state.soldSeats());
			int unavailable = (int) seats.stream().filter(seat -> taken.contains(seat.id())).count();
			return new Availability(seats.size(), seats.size() - unavailable);
		}
		int capacity = zone.capacity() != null ? zone.capacity() : 0;
		return new Availability(capacity, Math.max(0, capacity - state.heldPlaces() - state.soldPlaces()));
	}

	private ZoneInfo zone(long eventId, long zoneId) {
		catalog.approvedEvent(eventId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		return catalog.zoneOfEvent(eventId, zoneId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ZONE_NOT_FOUND"));
	}

}
