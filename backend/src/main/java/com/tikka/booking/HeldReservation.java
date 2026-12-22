package com.tikka.booking;

import java.util.List;

/** A reservation whose timer is frozen because it is being paid. */
public record HeldReservation(String id, long accountId, long eventId, long zoneId, List<Long> seatIds, int quantity,
		long remainingMillis) {
}
