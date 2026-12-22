package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Case 27: the last word belongs to PostgreSQL. Through the API this is never reached because
 * Redis stops it first, so the constraint of {@code V5__orders.sql} is tested directly with SQL.
 */
class OrderSeatConstraintTests extends OrderApiTest {

	private SeatedEvent show;

	private long ana;

	private long bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		ana = fixtures.accountId(newBuyer().email());
		bob = fixtures.accountId(newBuyer().email());
	}

	private UUID order(long account, String status) {
		return fixtures.order(account, show.eventId(), show.zoneId(), 1, status);
	}

	@Test
	void aSeatCannotBeInTwoActiveOrdersOfTheSameEvent() {
		UUID first = order(ana, "PENDING");
		UUID second = order(bob, "PENDING");
		fixtures.orderSeat(first, show.eventId(), show.seat(0), true);

		assertThatThrownBy(() -> fixtures.orderSeat(second, show.eventId(), show.seat(0), true))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void aSeatCannotBeInAPendingOrderAndInAPaidOrderAtTheSameTime() {
		UUID paid = order(ana, "PAID");
		UUID pending = order(bob, "PENDING");
		fixtures.orderSeat(paid, show.eventId(), show.seat(0), true);

		assertThatThrownBy(() -> fixtures.orderSeat(pending, show.eventId(), show.seat(0), true))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void anotherSeatOfTheSameEventCanBeInAnotherActiveOrder() {
		UUID first = order(ana, "PAID");
		UUID second = order(bob, "PAID");
		fixtures.orderSeat(first, show.eventId(), show.seat(0), true);

		assertThatCode(() -> fixtures.orderSeat(second, show.eventId(), show.seat(1), true)).doesNotThrowAnyException();
	}

	@Test
	void theSameSeatCanBeInActiveOrdersOfDifferentEvents() {
		SeatedEvent other = anotherEventInTheSameVenue(show);
		UUID inFirstEvent = order(ana, "PAID");
		UUID inOtherEvent = fixtures.order(bob, other.eventId(), other.zoneId(), 1, "PAID");
		fixtures.orderSeat(inFirstEvent, show.eventId(), show.seat(0), true);

		assertThatCode(() -> fixtures.orderSeat(inOtherEvent, other.eventId(), other.seat(0), true))
				.doesNotThrowAnyException();
	}

	@Test
	void aSeatOfAnInactiveOrderCanBeInAnActiveOrderAgain() {
		UUID failed = order(ana, "FAILED");
		UUID next = order(bob, "PENDING");
		fixtures.orderSeat(failed, show.eventId(), show.seat(0), false);

		assertThatCode(() -> fixtures.orderSeat(next, show.eventId(), show.seat(0), true)).doesNotThrowAnyException();
	}

	@Test
	void aSeatCanBeInSeveralInactiveOrdersOfTheSameEvent() {
		UUID expired = order(ana, "EXPIRED");
		UUID refunded = order(bob, "REFUNDED");
		fixtures.orderSeat(expired, show.eventId(), show.seat(0), false);

		assertThatCode(() -> fixtures.orderSeat(refunded, show.eventId(), show.seat(0), false))
				.doesNotThrowAnyException();
	}

	@Test
	void deactivatingTheSeatOfAnOrderMakesRoomForAnotherActiveOrder() {
		UUID first = order(ana, "PENDING");
		UUID second = order(bob, "PENDING");
		fixtures.orderSeat(first, show.eventId(), show.seat(0), true);
		jdbc.update("UPDATE order_seat SET active = FALSE WHERE order_id = ?", first);

		assertThatCode(() -> fixtures.orderSeat(second, show.eventId(), show.seat(0), true)).doesNotThrowAnyException();
	}

	@Test
	void aSeatCannotBeTwiceInTheSameOrder() {
		UUID order = order(ana, "PENDING");
		fixtures.orderSeat(order, show.eventId(), show.seat(0), true);

		assertThatThrownBy(() -> fixtures.orderSeat(order, show.eventId(), show.seat(0), false))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void theRejectedRowIsNotLeftBehind() {
		UUID first = order(ana, "PENDING");
		UUID second = order(bob, "PENDING");
		fixtures.orderSeat(first, show.eventId(), show.seat(0), true);
		assertThatThrownBy(() -> fixtures.orderSeat(second, show.eventId(), show.seat(0), true))
				.isInstanceOf(DataIntegrityViolationException.class);

		Integer active = jdbc.queryForObject(
				"SELECT count(*) FROM order_seat WHERE event_id = ? AND seat_id = ? AND active", Integer.class,
				show.eventId(), show.seat(0));
		assertThat(active).isEqualTo(1);
	}

}
