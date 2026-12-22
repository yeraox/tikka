package com.tikka.booking;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/** A reservation as the API shows it. While it is being paid its timer is frozen and {@code expiresAt} is null. */
record ReservationView(String id, long eventId, long zoneId, List<Long> seatIds, int quantity, Instant expiresAt,
		boolean extended, String status) {

	/** From a store answer: id, event, zone, quantity, seats, expiry (ms), extension flag and state. */
	static ReservationView of(RedisReservations.Answer answer) {
		List<Long> seats = answer.text(4).isEmpty() ? List.of()
				: Arrays.stream(answer.text(4).split(",")).map(Long::valueOf).toList();
		String expiry = answer.text(5);
		return new ReservationView(answer.text(0), Long.parseLong(answer.text(1)), Long.parseLong(answer.text(2)), seats,
				Integer.parseInt(answer.text(3)), expiry.isEmpty() ? null : Instant.ofEpochMilli(Long.parseLong(expiry)),
				"1".equals(answer.text(6)), answer.text(7));
	}

}
