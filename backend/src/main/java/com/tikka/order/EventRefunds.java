package com.tikka.order;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.tikka.realtime.Notifications;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives back every purchase of an event that is cancelled. */
@Component
public class EventRefunds {

	private record Owner(UUID order, long account) {
	}

	private final JdbcClient jdbc;

	private final PaymentGateway gateway;

	private final Notifications notifications;

	EventRefunds(JdbcClient jdbc, PaymentGateway gateway, Notifications notifications) {
		this.jdbc = jdbc;
		this.gateway = gateway;
		this.notifications = notifications;
	}

	/**
	 * Within the transaction that cancels the event, whose rows are locked: paid orders are refunded and their tickets are
	 * no longer valid; those still being paid expire, and are refunded if the charge arrives later. Returns what is to be
	 * done once it is committed: asking for the money back and telling the buyers.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Runnable giveBackAll(long eventId) {
		List<Owner> paid = settle(eventId, "PAID", "REFUNDED");
		List<Owner> pending = settle(eventId, "PENDING", "EXPIRED");
		jdbc.sql("UPDATE order_seat SET active = FALSE WHERE active AND event_id IN (SELECT id FROM event WHERE series_id = ?)")
				.param(eventId).update();
		jdbc.sql("DELETE FROM ticket WHERE order_id IN (SELECT id FROM orders WHERE series_id = ?)").param(eventId).update();
		List<Runnable> after = new ArrayList<>();
		for (Owner owner : paid) {
			after.add(() -> gateway.refund(owner.order()));
			after.add(() -> notifications.orderChanged(owner.account(), owner.order().toString(), "REFUNDED", false));
		}
		for (Owner owner : pending) {
			after.add(() -> notifications.orderChanged(owner.account(), owner.order().toString(), "EXPIRED", false));
		}
		return () -> after.forEach(Runnable::run);
	}

	private List<Owner> settle(long eventId, String from, String to) {
		return jdbc.sql("UPDATE orders SET status = ?, updated_at = now() WHERE series_id = ? AND status = ? RETURNING id, account_id")
				.params(to, eventId, from).query((rs, i) -> new Owner(rs.getObject(1, UUID.class), rs.getLong(2))).list();
	}

}
