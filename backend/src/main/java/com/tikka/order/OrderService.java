package com.tikka.order;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.tikka.ApiException;
import com.tikka.booking.HeldReservation;
import com.tikka.booking.ReservationHolds;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.SaleInfo;
import com.tikka.order.OrderViews.OrderView;
import com.tikka.order.OrderViews.TicketView;
import com.tikka.realtime.Notifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orders. The order is written to PostgreSQL as pending BEFORE the charge is asked for, and PostgreSQL's
 * constraints and locks have the last word on what can be sold, whatever Redis said.
 */
@Service
class OrderService {

	private static final Logger log = LoggerFactory.getLogger(OrderService.class);

	private static final String TICKETS = """
			SELECT t.code, o.id, o.event_id, e.name, e.starts_at, z.name, s.row_label, s.number
			FROM ticket t
			JOIN orders o ON o.id = t.order_id
			JOIN event e ON e.id = o.event_id
			JOIN zone z ON z.id = o.zone_id
			LEFT JOIN seat s ON s.id = t.seat_id
			""";

	private static final String ALREADY_PURCHASED = "ALREADY_PURCHASED_IN_EVENT";

	/** Index of V10: one PENDING or PAID order per account and event. */
	private static final String ONE_PURCHASE_INDEX = "orders_one_purchase_per_event_idx";

	/** Reasons not to pay that no retry can change: the reservation is given back. */
	private static final Set<String> UNPAYABLE = Set.of("SEATS_UNAVAILABLE", ALREADY_PURCHASED);

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final ReservationHolds holds;

	private final PaymentGateway gateway;

	private final CatalogLookup catalog;

	private final OrderProperties properties;

	private final Notifications notifications;

	OrderService(JdbcClient jdbc, TransactionTemplate tx, ReservationHolds holds, PaymentGateway gateway,
			CatalogLookup catalog, OrderProperties properties, Notifications notifications) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.holds = holds;
		this.gateway = gateway;
		this.catalog = catalog;
		this.properties = properties;
		this.notifications = notifications;
	}

	// ------------------------------------------------------------------ paying

	OrderView pay(long account, String reservationId, String cardNumber) {
		String reservation = reservationId(reservationId);
		HeldReservation held = holds.freezeForPayment(account, reservation);
		UUID orderId = UUID.randomUUID();
		BigDecimal amount;
		try {
			amount = tx.execute(status -> createPending(orderId, account, held, cardNumber));
		}
		catch (ApiException e) {
			giveUp(held.id(), UNPAYABLE.contains(codeOf(e)));
			throw e;
		}
		catch (DataIntegrityViolationException e) {
			giveUp(held.id(), true);
			boolean purchased = String.valueOf(e.getMostSpecificCause().getMessage()).contains(ONE_PURCHASE_INDEX);
			throw new ApiException(HttpStatus.CONFLICT, purchased ? ALREADY_PURCHASED : "SEATS_UNAVAILABLE");
		}
		catch (RuntimeException e) {
			giveUp(held.id(), false);
			throw e;
		}
		gateway.charge(orderId, amount, cardNumber);
		return find(orderId, account).orElseThrow();
	}

	/** Writes the pending order, checking the limits and the places under locks. Returns the amount. */
	private BigDecimal createPending(UUID orderId, long account, HeldReservation held, String cardNumber) {
		SaleInfo event = catalog.approvedEvent(held.eventId())
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		String fingerprint = fingerprint(cardNumber);
		// No lock per account: a unique index allows one active order per account and event. A card can be
		// used by many accounts at once, so it does need one.
		lock("card:" + fingerprint + ":" + held.eventId());

		int bought = jdbc.sql("""
				SELECT COALESCE(SUM(quantity), 0) FROM orders
				WHERE account_id = ? AND event_id = ? AND status IN ('PENDING', 'PAID')""")
				.param(account).param(held.eventId()).query(Integer.class).single();
		if (bought > 0) {
			throw new ApiException(HttpStatus.CONFLICT, ALREADY_PURCHASED);
		}
		if (held.quantity() > event.purchaseLimit()) {
			throw new ApiException(HttpStatus.CONFLICT, "PURCHASE_LIMIT_EXCEEDED");
		}
		int onCard = jdbc.sql("""
				SELECT COALESCE(SUM(quantity), 0) FROM orders
				WHERE card_fingerprint = ? AND event_id = ? AND status IN ('PENDING', 'PAID')""")
				.param(fingerprint).param(held.eventId()).query(Integer.class).single();
		if (onCard + held.quantity() > event.purchaseLimit()) {
			throw new ApiException(HttpStatus.CONFLICT, "CARD_LIMIT_EXCEEDED");
		}
		if (held.seatIds().isEmpty()) {
			checkGeneralCapacity(held);
		}

		int attempt = jdbc.sql("SELECT count(*) FROM orders WHERE account_id = ? AND event_id = ?")
				.param(account).param(held.eventId()).query(Integer.class).single() + 1;
		BigDecimal amount = catalog.priceOf(held.eventId(), held.zoneId())
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"))
				.multiply(BigDecimal.valueOf(held.quantity()));
		jdbc.sql("""
				INSERT INTO orders (id, account_id, reservation_id, event_id, zone_id, quantity, amount, status,
				                    attempt, card_last4, card_fingerprint)
				VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)""")
				.params(orderId, account, UUID.fromString(held.id()), held.eventId(), held.zoneId(), held.quantity(),
						amount, attempt, cardNumber.substring(cardNumber.length() - 4), fingerprint)
				.update();
		for (long seat : held.seatIds()) {
			jdbc.sql("INSERT INTO order_seat (order_id, event_id, seat_id) VALUES (?, ?, ?)")
					.params(orderId, held.eventId(), seat).update();
		}
		return amount;
	}

	/** A general zone never sells more than its capacity: the row is locked while the sum is taken. */
	private void checkGeneralCapacity(HeldReservation held) {
		Integer capacity = jdbc.sql("SELECT capacity FROM event_zone WHERE event_id = ? AND zone_id = ? FOR UPDATE")
				.param(held.eventId()).param(held.zoneId()).query(Integer.class).optional().orElse(0);
		int active = jdbc.sql("""
				SELECT COALESCE(SUM(quantity), 0) FROM orders
				WHERE event_id = ? AND zone_id = ? AND status IN ('PENDING', 'PAID')""")
				.param(held.eventId()).param(held.zoneId()).query(Integer.class).single();
		if (active + held.quantity() > capacity) {
			throw new ApiException(HttpStatus.CONFLICT, "SEATS_UNAVAILABLE");
		}
	}

	private void lock(String key) {
		jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) locked")
				.param(key).query(Integer.class).single();
	}

	/** The payment could not start: the reservation is released, or it goes back to how it was. */
	private void giveUp(String reservationId, boolean release) {
		try {
			if (release) {
				holds.cancel(reservationId);
			}
			else {
				holds.thaw(reservationId, java.time.Duration.ZERO);
			}
		}
		catch (RuntimeException e) {
			log.warn("Could not restore reservation {} after a failed payment start: {}", reservationId, e.getMessage());
		}
	}

	// ------------------------------------------------------------------ the processor answers

	void apply(String deliveryId, UUID orderId, PaymentOutcomes.Outcome outcome) {
		List<Runnable> afterCommit = new ArrayList<>();
		tx.executeWithoutResult(status -> settle(deliveryId, orderId, outcome, afterCommit));
		afterCommit.forEach(Runnable::run);
	}

	private void settle(String deliveryId, UUID orderId, PaymentOutcomes.Outcome outcome, List<Runnable> afterCommit) {
		int fresh = jdbc.sql("INSERT INTO webhook_event (event_id, order_id) VALUES (?, ?) ON CONFLICT DO NOTHING")
				.param(deliveryId).param(orderId).update();
		if (fresh == 0) {
			return;
		}
		Optional<OrderRow> found = jdbc.sql("""
				SELECT id, account_id, reservation_id, event_id, zone_id, quantity, status FROM orders
				WHERE id = ? FOR UPDATE""")
				.param(orderId).query(OrderService::row).optional();
		OrderRow order = found.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
		switch (order.status()) {
			case "PENDING" -> {
				if (outcome == PaymentOutcomes.Outcome.APPROVED) {
					pay(order, afterCommit);
				}
				else {
					decline(order, afterCommit);
				}
			}
			case "EXPIRED" -> {
				if (outcome == PaymentOutcomes.Outcome.APPROVED) {
					setStatus(order.id(), "REFUNDED");
					afterCommit.add(() -> gateway.refund(order.id()));
					afterCommit.add(() -> notifications.orderChanged(order.accountId(), order.id().toString(), "REFUNDED", false));
				}
			}
			default -> {
				// already settled: nothing to change
			}
		}
	}

	private void pay(OrderRow order, List<Runnable> afterCommit) {
		setStatus(order.id(), "PAID");
		afterCommit.add(() -> notifications.orderChanged(order.accountId(), order.id().toString(), "PAID", false));
		List<Long> seats = seatsOf(order.id());
		if (seats.isEmpty()) {
			for (int i = 0; i < order.quantity(); i++) {
				issueTicket(order.id(), null);
			}
		}
		else {
			seats.forEach(seat -> issueTicket(order.id(), seat));
		}
		afterCommit.add(() -> guarded("sell the places of order " + order.id(),
				() -> holds.sell(order.reservationId().toString(), order.id().toString(), order.eventId(),
						order.zoneId(), seats, order.quantity())));
	}

	private void decline(OrderRow order, List<Runnable> afterCommit) {
		setStatus(order.id(), "FAILED");
		jdbc.sql("UPDATE order_seat SET active = FALSE WHERE order_id = ?").param(order.id()).update();
		int failed = jdbc.sql("SELECT count(*) FROM orders WHERE account_id = ? AND event_id = ? AND status = 'FAILED'")
				.param(order.accountId()).param(order.eventId()).query(Integer.class).single();
		String reservation = order.reservationId().toString();
		afterCommit.add(() -> notifications.orderChanged(order.accountId(), order.id().toString(), "FAILED", failed == 1));
		if (failed == 1) {
			afterCommit.add(() -> guarded("return reservation " + reservation + " after a declined charge",
					() -> holds.thaw(reservation, properties.minRetryTime())));
		}
		else {
			afterCommit.add(() -> guarded("release reservation " + reservation + " after a second declined charge",
					() -> holds.cancel(reservation)));
		}
	}

	/** Orders the processor never answered stop waiting: the places go back on sale. */
	void expireUnanswered() {
		List<UUID> stale = jdbc.sql("""
				SELECT id FROM orders WHERE status = 'PENDING' AND created_at < ?""")
				.param(Timestamp.from(Instant.now().minus(properties.responseTimeout())))
				.query(UUID.class).list();
		for (UUID id : stale) {
			String[] reservation = new String[1];
			long[] account = new long[1];
			Boolean expired = tx.execute(status -> {
				int changed = jdbc.sql("UPDATE orders SET status = 'EXPIRED', updated_at = now() WHERE id = ? AND status = 'PENDING'")
						.param(id).update();
				if (changed == 0) {
					return false;
				}
				jdbc.sql("UPDATE order_seat SET active = FALSE WHERE order_id = ?").param(id).update();
				reservation[0] = jdbc.sql("SELECT reservation_id::text FROM orders WHERE id = ?").param(id)
						.query(String.class).single();
				account[0] = jdbc.sql("SELECT account_id FROM orders WHERE id = ?").param(id).query(Long.class).single();
				return true;
			});
			if (Boolean.TRUE.equals(expired)) {
				guarded("release the reservation of the expired order " + id, () -> holds.cancel(reservation[0]));
				notifications.orderChanged(account[0], id.toString(), "EXPIRED", false);
			}
		}
	}

	// ------------------------------------------------------------------ reading

	Optional<OrderView> find(UUID id, long account) {
		Optional<OrderView> order = jdbc.sql("""
				SELECT id, status, reservation_id, event_id, zone_id, quantity, amount, attempt, card_last4
				FROM orders WHERE id = ? AND account_id = ?""")
				.param(id).param(account)
				.query((rs, i) -> new OrderView(rs.getString("id"), rs.getString("status"),
						rs.getString("reservation_id"), rs.getLong("event_id"), rs.getLong("zone_id"),
						rs.getInt("quantity"), rs.getBigDecimal("amount").setScale(2).toPlainString(),
						rs.getInt("attempt"), rs.getString("card_last4"), List.of()))
				.optional();
		return order.map(o -> new OrderView(o.id(), o.status(), o.reservationId(), o.eventId(), o.zoneId(),
				o.quantity(), o.amount(), o.attempt(), o.cardLast4(),
				"PAID".equals(o.status()) ? ticketsOfOrder(id) : List.of()));
	}

	List<TicketView> ticketsOfOrder(UUID orderId) {
		return jdbc.sql(TICKETS + " WHERE o.id = ? ORDER BY t.id").param(orderId)
				.query(OrderService::ticket).list();
	}

	List<TicketView> ticketsOf(long account) {
		return jdbc.sql(TICKETS + " WHERE o.account_id = ? AND o.status = 'PAID' ORDER BY e.starts_at, t.id")
				.param(account).query(OrderService::ticket).list();
	}

	// ------------------------------------------------------------------ helpers

	private record OrderRow(UUID id, long accountId, UUID reservationId, long eventId, long zoneId, int quantity,
			String status) {
	}

	private static OrderRow row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
		return new OrderRow(rs.getObject("id", UUID.class), rs.getLong("account_id"),
				rs.getObject("reservation_id", UUID.class), rs.getLong("event_id"), rs.getLong("zone_id"),
				rs.getInt("quantity"), rs.getString("status"));
	}

	private static TicketView ticket(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
		return new TicketView(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getString(4),
				rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), (Integer) rs.getObject(8));
	}

	private void setStatus(UUID id, String status) {
		jdbc.sql("UPDATE orders SET status = ?, updated_at = now() WHERE id = ?").param(status).param(id).update();
	}

	private List<Long> seatsOf(UUID orderId) {
		return jdbc.sql("SELECT seat_id FROM order_seat WHERE order_id = ? ORDER BY seat_id")
				.param(orderId).query(Long.class).list();
	}

	private void issueTicket(UUID orderId, Long seatId) {
		int inserted = 0;
		while (inserted == 0) {
			inserted = jdbc.sql("INSERT INTO ticket (code, order_id, seat_id) VALUES (?, ?, ?) ON CONFLICT (code) DO NOTHING")
					.param(TicketCodes.next()).param(orderId).param(seatId).update();
		}
	}

	private String fingerprint(String cardNumber) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(properties.cardFingerprintKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(cardNumber.getBytes(StandardCharsets.UTF_8)));
		}
		catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String reservationId(String id) {
		try {
			return UUID.fromString(id).toString();
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND");
		}
	}

	private static String codeOf(ApiException e) {
		var properties = e.getBody().getProperties();
		return properties == null ? "" : String.valueOf(properties.get("code"));
	}

	private static void guarded(String what, Runnable action) {
		try {
			action.run();
		}
		catch (RuntimeException e) {
			log.warn("Could not {}: {}. PostgreSQL has it right; the periodic reconciliation will fix Redis.", what,
					e.getMessage());
		}
	}

}
