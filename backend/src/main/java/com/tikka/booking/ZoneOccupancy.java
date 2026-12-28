package com.tikka.booking;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

/** What other modules may ask about the availability of a zone: what is taken right now. */
@Component
public class ZoneOccupancy {

	/** Seats held or sold in the whole event, not just in the zone, and the places held and sold in a general zone. */
	public record Taken(Set<Long> seatIds, int heldPlaces, int soldPlaces) {
	}

	private final RedisReservations store;

	ZoneOccupancy(RedisReservations store) {
		this.store = store;
	}

	/** Answers 503 {@code RESERVATIONS_UNAVAILABLE} when Redis cannot be reached. */
	public Taken of(long eventId, long zoneId) {
		RedisReservations.ZoneState state = store.zoneState(eventId, zoneId);
		Set<Long> seats = new HashSet<>(state.heldSeats());
		seats.addAll(state.soldSeats());
		return new Taken(seats, state.heldPlaces(), state.soldPlaces());
	}

}
