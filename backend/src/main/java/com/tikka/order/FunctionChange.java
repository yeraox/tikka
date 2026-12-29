package com.tikka.order;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.tikka.ApiException;
import com.tikka.booking.SoldPlaces;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.FunctionInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Moves a paid order to another function (date) of its event: same zone, same number of places, no money. The new
 * places are taken in Redis first, so that nobody else gets them meanwhile; PostgreSQL has the last word; and only then
 * the old ones are free.
 */
@Service
class FunctionChange {

	private static final Logger log = LoggerFactory.getLogger(FunctionChange.class);

	/** Before either function: later, the door lists are being prepared. */
	private static final Duration LATEST = Duration.ofHours(48);

	private record Paid(long eventId, long zoneId, int quantity, String status) {
	}

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final CatalogLookup catalog;

	private final SoldPlaces places;

	private final OrderService orders;

	FunctionChange(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog, SoldPlaces places, OrderService orders) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
		this.places = places;
		this.orders = orders;
	}

	OrderViews.OrderView change(long account, UUID orderId, long toEvent, List<Long> seatIds, Boolean accessibilityDeclared) {
		Paid order = paid(account, orderId, "");
		requireMovable(order.eventId(), toEvent);
		String id = orderId.toString();
		places.take(id, toEvent, order.zoneId(), order.quantity(), seatIds, accessibilityDeclared);
		List<Long> chosen = seatIds == null ? List.of() : seatIds;
		List<Long> before;
		try {
			before = tx.execute(status -> move(account, orderId, order, toEvent, chosen));
		}
		catch (RuntimeException e) {
			places.giveBack(id, toEvent, order.zoneId(), order.quantity(), chosen);
			throw e instanceof DataIntegrityViolationException ? new ApiException(HttpStatus.CONFLICT, "SEATS_UNAVAILABLE") : e;
		}
		try {
			places.giveBack(id, order.eventId(), order.zoneId(), order.quantity(), before);
		}
		catch (RuntimeException e) {
			log.warn("Order {} changed its function, but its old places could not be freed: {}", id, e.getMessage());
		}
		return orders.find(orderId, account).orElseThrow();
	}

	private Paid paid(long account, UUID orderId, String locking) {
		Paid order = jdbc.sql("SELECT event_id, zone_id, quantity, status FROM orders WHERE id = ? AND account_id = ?" + locking)
				.param(orderId).param(account)
				.query((rs, i) -> new Paid(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getString(4))).optional()
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
		if (!"PAID".equals(order.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "ORDER_NOT_PAID");
		}
		return order;
	}

	private void requireMovable(long from, long to) {
		List<FunctionInfo> functions = catalog.functionsOf(from);
		if (from == to || functions.stream().noneMatch(f -> f.id() == to) || catalog.approvedEvent(to).isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FUNCTION");
		}
		Instant earliest = Instant.now().plus(LATEST);
		if (functions.stream().anyMatch(f -> (f.id() == from || f.id() == to) && f.startsAt().isBefore(earliest))) {
			throw new ApiException(HttpStatus.CONFLICT, "CHANGE_TOO_LATE");
		}
	}

	/** Returns the seats it had. Its tickets are issued again, so that the old codes are no longer valid. */
	private List<Long> move(long account, UUID orderId, Paid read, long toEvent, List<Long> seatIds) {
		// The events before the order, as whoever cancels one does.
		List.of(read.eventId(), toEvent).stream().sorted().forEach(event -> catalog.approvedEventForUpdate(event)
				.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FUNCTION")));
		Paid order = paid(account, orderId, " FOR UPDATE");
		if (order.eventId() != read.eventId()) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
		}
		if (seatIds.isEmpty()) {
			orders.requireCapacity(toEvent, order.zoneId(), order.quantity(), "ZONE_FULL");
		}
		List<Long> before = orders.seatsOf(orderId);
		jdbc.sql("DELETE FROM ticket WHERE order_id = ?").param(orderId).update();
		jdbc.sql("DELETE FROM order_seat WHERE order_id = ?").param(orderId).update();
		jdbc.sql("UPDATE orders SET event_id = ?, updated_at = now() WHERE id = ?").param(toEvent).param(orderId).update();
		orders.insertSeats(orderId, toEvent, seatIds);
		orders.issueTickets(orderId, seatIds, order.quantity());
		return before;
	}

}
