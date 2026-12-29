package com.tikka.order;

import java.time.Duration;
import java.util.List;

import com.tikka.booking.BoughtTickets;
import com.tikka.booking.HoldsRestorer;
import com.tikka.booking.ReservationHolds;
import com.tikka.booking.StateRecovery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The periodic jobs of the orders and what ties Redis to PostgreSQL: how many places an account already has,
 * the rebuilding of Redis from what PostgreSQL sold or is charging, and the expiry of orders nobody answered.
 */
@Component
class OrderMaintenance implements BoughtTickets, StateRecovery {

	private static final Logger log = LoggerFactory.getLogger(OrderMaintenance.class);

	private final JdbcClient jdbc;

	private final OrderService orders;

	private final ReservationHolds holds;

	OrderMaintenance(JdbcClient jdbc, OrderService orders, ReservationHolds holds) {
		this.jdbc = jdbc;
		this.orders = orders;
		this.holds = holds;
	}

	@Override
	public int placesOf(long accountId, long eventId) {
		return jdbc.sql("""
				SELECT COALESCE(SUM(quantity), 0) FROM orders
				WHERE account_id = ? AND series_id = (SELECT series_id FROM event WHERE id = ?) AND status IN ('PENDING', 'PAID')""")
				.param(accountId).param(eventId).query(Integer.class).single();
	}

	/** Writes back, idempotently, every sold place and every place of a pending order of events not yet over. */
	@Override
	public void restore(HoldsRestorer redis) {
		jdbc.sql("""
				SELECT o.id, o.reservation_id, o.account_id, o.event_id, o.zone_id, o.quantity, o.status,
				       COALESCE(string_agg(os.seat_id::text, ',' ORDER BY os.seat_id), '') AS seats
				FROM orders o
				JOIN event e ON e.id = o.event_id
				LEFT JOIN order_seat os ON os.order_id = o.id
				WHERE o.status IN ('PAID', 'PENDING') AND e.starts_at > now() - interval '1 day'
				GROUP BY o.id""")
				.query((rs, i) -> {
					List<Long> seats = rs.getString("seats").isEmpty() ? List.of()
							: java.util.Arrays.stream(rs.getString("seats").split(",")).map(Long::valueOf).toList();
					if ("PAID".equals(rs.getString("status"))) {
						redis.restoreSold(rs.getString("reservation_id"), rs.getString("id"), rs.getLong("event_id"),
								rs.getLong("zone_id"), seats, rs.getInt("quantity"));
					}
					else {
						redis.restorePending(rs.getString("reservation_id"), rs.getLong("account_id"),
								rs.getLong("event_id"), rs.getLong("zone_id"), seats, rs.getInt("quantity"));
					}
					return 0;
				})
				.list();
	}

	@Scheduled(fixedDelayString = "${tikka.payment.sweep-interval:PT1S}")
	void expireUnansweredOrders() {
		try {
			orders.expireUnanswered();
		}
		catch (RuntimeException e) {
			log.warn("Could not expire unanswered orders: {}", e.getMessage());
		}
	}

	/** Compares Redis with PostgreSQL and fixes what is missing or stuck. PostgreSQL has the last word. */
	@Scheduled(fixedDelayString = "${tikka.reconciliation.interval:PT30S}")
	void reconcile() {
		try {
			restore(holds);
			holds.markLoaded();
			for (String reservation : holds.payingFor(Duration.ofSeconds(10))) {
				Integer pending = jdbc.sql("SELECT count(*) FROM orders WHERE reservation_id = ?::uuid AND status = 'PENDING'")
						.param(reservation).query(Integer.class).single();
				if (pending == 0) {
					holds.cancel(reservation);
				}
			}
		}
		catch (RuntimeException e) {
			log.warn("Reconciliation between Redis and PostgreSQL failed: {}", e.getMessage());
		}
	}

}
