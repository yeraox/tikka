package com.tikka.booking;

import java.time.Duration;
import java.util.List;

import com.tikka.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** What the payment flow does to a reservation. */
@Component
public class ReservationHolds implements HoldsRestorer {

	private final RedisReservations store;

	ReservationHolds(RedisReservations store) {
		this.store = store;
	}

	/** Whether the account has a purchase half-way, held or being paid. */
	public boolean hasLive(long accountId) {
		return !store.mine(accountId).isEmpty();
	}

	/** Stops the timer and keeps the places held. 404 if it is not mine or has gone, 409 if already being paid. */
	public HeldReservation freezeForPayment(long accountId, String reservationId) {
		RedisReservations.Answer answer = store.freeze(reservationId, accountId);
		if ("PAYMENT_IN_PROGRESS".equals(answer.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_IN_PROGRESS");
		}
		if (!answer.ok()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND");
		}
		List<Long> seats = answer.text(4).isEmpty() ? List.of()
				: java.util.Arrays.stream(answer.text(4).split(",")).map(Long::valueOf).toList();
		return new HeldReservation(answer.text(0), accountId, Long.parseLong(answer.text(1)),
				Long.parseLong(answer.text(2)), seats, Integer.parseInt(answer.text(3)), Long.parseLong(answer.text(5)));
	}

	/** Back to a normal reservation, with the time it had left or {@code minimum}, whichever is more. */
	public void thaw(String reservationId, Duration minimum) {
		store.thaw(reservationId, minimum);
	}

	/** Releases the reservation and its places. */
	public void cancel(String reservationId) {
		store.cancel(reservationId);
	}

	/** The places become sold. Safe to repeat for the same order. */
	public void sell(String reservationId, String orderId, long eventId, long zoneId, List<Long> seatIds, int quantity) {
		store.restoreSold(reservationId, orderId, eventId, zoneId, seatIds, quantity);
	}

	@Override
	public void restoreSold(String reservationId, String orderId, long eventId, long zoneId, List<Long> seatIds,
			int quantity) {
		sell(reservationId, orderId, eventId, zoneId, seatIds, quantity);
	}

	@Override
	public void restorePending(String reservationId, long accountId, long eventId, long zoneId, List<Long> seatIds,
			int quantity) {
		store.restorePending(reservationId, accountId, eventId, zoneId, seatIds, quantity);
	}

	/** Ids of the reservations that have been in payment for longer than {@code age}. */
	public List<String> payingFor(Duration age) {
		return store.payingFor(age);
	}

	/** Declares Redis up to date with PostgreSQL. */
	public void markLoaded() {
		store.markLoaded();
	}

}
