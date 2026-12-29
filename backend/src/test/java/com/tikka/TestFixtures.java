package com.tikka;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/** Arranges rows with SQL for tests. Nothing here verifies behavior. */
public class TestFixtures {

	private final JdbcTemplate jdbc;

	private Long organizerId;

	private int pastSales;

	/** Events whose sale is over only because another one took the turn, not because the test said so. */
	private final Set<Long> waiting = new HashSet<>();

	public TestFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public long venue(String name) {
		return jdbc.queryForObject("INSERT INTO venue (name) VALUES (?) RETURNING id", Long.class, name);
	}

	/** Sets the kind of venue: STADIUM, ARENA, THEATRE or CLUB. */
	public void venueType(long venueId, String type) {
		jdbc.update("UPDATE venue SET type = ? WHERE id = ?", type, venueId);
	}

	public long zone(long venueId, String name, String type) {
		return jdbc.queryForObject("INSERT INTO zone (venue_id, name, type) VALUES (?, ?, ?) RETURNING id",
				Long.class, venueId, name, type);
	}

	/** Its sale lasts two hours. */
	public long event(long venueId, String name, String status, Instant startsAt, Instant saleOpensAt) {
		return event(venueId, name, status, startsAt, saleOpensAt, saleOpensAt.plus(2, ChronoUnit.HOURS));
	}

	public long event(long venueId, String name, String status, Instant startsAt, Instant saleOpensAt, Instant saleClosesAt) {
		return jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, venueId, organizer(), name,
				Timestamp.from(startsAt), Timestamp.from(saleOpensAt), Timestamp.from(saleClosesAt), status);
	}

	/** One more function (date) of an existing event, with the same zones, prices and sale. Returns its id. */
	public long functionOf(long eventId, Instant startsAt) {
		long id = jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, purchase_limit, main_id)
				SELECT venue_id, organizer_id, name, ?, sale_opens_at, sale_closes_at, status, purchase_limit, id
				FROM event WHERE id = ? RETURNING id""", Long.class, Timestamp.from(startsAt), eventId);
		jdbc.update("""
				INSERT INTO event_zone (event_id, zone_id, price, capacity)
				SELECT ?, zone_id, price, capacity FROM event_zone WHERE event_id = ?""", id, eventId);
		return id;
	}

	/** Arranges the clock: moves the current sale window of an event. */
	public void saleWindow(long eventId, Instant opensAt, Instant closesAt) {
		waiting.remove(eventId);
		jdbc.update("UPDATE event SET sale_opens_at = ?, sale_closes_at = ? WHERE id = ?", Timestamp.from(opensAt),
				Timestamp.from(closesAt), eventId);
	}

	/** Makes an existing account the organizer of an event. */
	public void organizedBy(long eventId, long accountId) {
		jdbc.update("UPDATE event SET organizer_id = ? WHERE id = ?", accountId, eventId);
	}

	/**
	 * An approved event that starts in {@code daysFromNow} days, on sale now. There is one sale at a time: whichever
	 * was open waits ({@link #onSale} gives it the turn again). A reservation outlives the sale it was made in.
	 */
	public long approvedEvent(long venueId, String name, long daysFromNow) {
		return approvedEvent(venueId, name, Instant.now().plus(daysFromNow, ChronoUnit.DAYS));
	}

	public long approvedEvent(long venueId, String name, Instant startsAt) {
		long event = event(venueId, name, "DRAFT", startsAt, Instant.now());
		onSale(event);
		jdbc.update("UPDATE event SET status = 'APPROVED' WHERE id = ?", event);
		return event;
	}

	/** Time passes: the sale of this event opened a minute ago, and any other that would coincide is over. */
	public void onSale(long eventId) {
		Instant opened = Instant.now().minus(1, ChronoUnit.MINUTES);
		Instant closes = opened.plus(2, ChronoUnit.HOURS);
		jdbc.queryForList("""
				SELECT id FROM event
				WHERE status = 'APPROVED' AND id <> ? AND series_id <> (SELECT series_id FROM event WHERE id = ?) AND sale_opens_at < ? AND sale_closes_at > ?""", Long.class,
				eventId, eventId, Timestamp.from(closes), Timestamp.from(opened)).forEach(other -> {
					saleIsOver(other);
					waiting.add(other);
				});
		saleWindow(eventId, opened, closes);
	}

	/** A buyer visits an event during its sale: if it was waiting, it takes the turn. */
	public void visit(long eventId) {
		if (waiting.contains(eventId)) {
			onSale(eventId);
		}
	}

	/** Time passes: the sale of this event was days ago, on a day of its own. It is no longer in the catalogue. */
	public void saleIsOver(long eventId) {
		Instant opened = Instant.now().minus(10L + ++pastSales, ChronoUnit.DAYS);
		saleWindow(eventId, opened, opened.plus(2, ChronoUnit.HOURS));
	}

	public long eventZone(long eventId, long zoneId, String price, Integer capacity) {
		return jdbc.queryForObject("""
				INSERT INTO event_zone (event_id, zone_id, price, capacity)
				VALUES (?, ?, ?, ?) RETURNING id""", Long.class, eventId, zoneId, new BigDecimal(price), capacity);
	}

	/** Sets the per-account purchase limit of an event. */
	public void purchaseLimit(long eventId, int limit) {
		jdbc.update("UPDATE event SET purchase_limit = ? WHERE id = ?", limit, eventId);
	}

	/** A plain seat. Its position is derived from the row and number so every seat has a distinct one. */
	public long seat(long zoneId, String row, int number) {
		return seat(zoneId, row, number, number * 10.0, (row.charAt(0) - 'A') * 10.0 + 5.0);
	}

	public long seat(long zoneId, String row, int number, double x, double y) {
		return jdbc.queryForObject("""
				INSERT INTO seat (zone_id, row_label, number, x, y) VALUES (?, ?, ?, ?, ?) RETURNING id""",
				Long.class, zoneId, row, number, x, y);
	}

	/** Seats 1..count of one row, in number order. */
	public long[] seats(long zoneId, String row, int count) {
		long[] ids = new long[count];
		for (int number = 1; number <= count; number++) {
			ids[number - 1] = seat(zoneId, row, number);
		}
		return ids;
	}

	/** Puts an aisle in a row, after that seat. */
	public void aisleAfter(long zoneId, String row, int number) {
		jdbc.update("UPDATE seat SET block = block + 1 WHERE zone_id = ? AND row_label = ? AND number > ?", zoneId, row, number);
	}

	/** An accessible seat at {@code number} and its companion seat at {@code number + 1}. Returns {accessible, companion}. */
	public long[] accessibleSeatWithCompanion(long zoneId, String row, int number) {
		long companion = seat(zoneId, row, number + 1);
		long accessible = jdbc.queryForObject("""
				INSERT INTO seat (zone_id, row_label, number, x, y, accessible, companion_seat_id)
				VALUES (?, ?, ?, ?, ?, TRUE, ?) RETURNING id""", Long.class,
				zoneId, row, number, number * 10.0, (row.charAt(0) - 'A') * 10.0 + 5.0, companion);
		return new long[] { accessible, companion };
	}

	/** An accessible seat without a companion. */
	public long accessibleSeat(long zoneId, String row, int number) {
		return jdbc.queryForObject("""
				INSERT INTO seat (zone_id, row_label, number, x, y, accessible)
				VALUES (?, ?, ?, ?, ?, TRUE) RETURNING id""", Long.class,
				zoneId, row, number, number * 10.0, (row.charAt(0) - 'A') * 10.0 + 5.0);
	}

	// ---------------------------------------------------------------- orders (phase 6)

	public long accountId(String email) {
		return jdbc.queryForObject("SELECT id FROM account WHERE email = ?", Long.class, email);
	}

	/** An order row as PostgreSQL would hold it, with no seats and no Redis counterpart. */
	public UUID order(long accountId, long eventId, long zoneId, int quantity, String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO orders (id, account_id, reservation_id, event_id, zone_id, quantity, amount, status,
				                    attempt, card_last4, card_fingerprint)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, '4242', ?)""",
				id, accountId, UUID.randomUUID(), eventId, zoneId, quantity, new BigDecimal("0.00"), status,
				"fingerprint-" + id);
		return id;
	}

	/** Links a seat to an order. {@code active} is true while the order is PENDING or PAID. */
	public void orderSeat(UUID orderId, long eventId, long seatId, boolean active) {
		jdbc.update("INSERT INTO order_seat (order_id, event_id, seat_id, active) VALUES (?, ?, ?, ?)",
				orderId, eventId, seatId, active);
	}

	/** Turns an order into a refunded one, as a refund would: its seats stop being active. */
	public void refund(String orderId) {
		jdbc.update("UPDATE orders SET status = 'REFUNDED' WHERE id = ?::uuid", orderId);
		jdbc.update("UPDATE order_seat SET active = FALSE WHERE order_id = ?::uuid", orderId);
	}

	private long organizer() {
		if (organizerId == null) {
			organizerId = jdbc.queryForObject("""
					INSERT INTO account (email, password_hash, role)
					VALUES ('organizer@test.local', 'x', 'ORGANIZER') RETURNING id""", Long.class);
		}
		return organizerId;
	}

}
