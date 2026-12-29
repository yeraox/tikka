package com.tikka.catalog;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.FunctionInfo;
import com.tikka.catalog.CatalogLookup.ZoneDetail;
import com.tikka.catalog.EventHistory.Action;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The changes that an organizer asks for in an approved event. What was approved stands until an administrator accepts
 * them. Only before its first sale opens, and never in the last two days: nobody has bought under other conditions.
 */
@Component
public class EventChanges {

	private static final Duration LATEST = Duration.ofHours(48);

	/** {@code starts}, those of its functions in order; {@code prices}, by zone. */
	public record Change(String reason, String name, List<Instant> starts, Map<Long, BigDecimal> prices, String status, String answer,
			Instant askedAt) {
	}

	private final JdbcClient jdbc;

	private final CatalogLookup catalog;

	private final SaleCalendar calendar;

	private final EventHistory history;

	EventChanges(JdbcClient jdbc, CatalogLookup catalog, SaleCalendar calendar, EventHistory history) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.calendar = calendar;
		this.history = history;
	}

	/** The last one asked for, decided or not. */
	public Optional<Change> last(long eventId) {
		return jdbc.sql("SELECT * FROM change_request WHERE event_id = ? ORDER BY id DESC LIMIT 1").param(eventId)
				.query((rs, i) -> new Change(rs.getString("reason"), rs.getString("name"),
						Arrays.stream(rs.getString("starts").split(",")).map(Instant::parse).toList(), prices(rs.getString("prices")),
						rs.getString("status"), rs.getString("answer"), rs.getTimestamp("created_at").toInstant()))
				.optional();
	}

	/** Ids of the events waiting for an answer, the oldest first. */
	public List<Long> pending() {
		return jdbc.sql("SELECT event_id FROM change_request WHERE status = 'PENDING' ORDER BY id").query(Long.class).list();
	}

	/** The caller has checked that the event is the organizer's. */
	@Transactional
	public void ask(EventDetail event, long accountId, String name, List<Instant> starts, Map<Long, BigDecimal> prices, String reason) {
		lock(event.id());
		List<Instant> sorted = starts.stream().sorted().toList();
		requireAllowed(event, sorted.getFirst());
		requireFits(event, sorted);
		if (!prices.keySet().equals(event.zones().stream().map(ZoneDetail::zoneId).collect(Collectors.toSet()))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ZONES");
		}
		try {
			jdbc.sql("INSERT INTO change_request (event_id, reason, name, starts, prices) VALUES (?, ?, ?, ?, ?)")
					.params(event.id(), reason.trim(), name.trim(),
							sorted.stream().map(Instant::toString).collect(Collectors.joining(",")),
							new TreeMap<>(prices).entrySet().stream().map(e -> e.getKey() + "=" + e.getValue().toPlainString())
									.collect(Collectors.joining(",")))
					.update();
		}
		catch (DuplicateKeyException e) {
			throw new ApiException(HttpStatus.CONFLICT, "CHANGE_PENDING");
		}
		history.add(event.id(), accountId, Action.CHANGE_ASKED, reason.trim());
	}

	@Transactional
	public void withdraw(long eventId, long accountId) {
		decide(eventId, "WITHDRAWN", null);
		history.add(eventId, accountId, Action.CHANGE_WITHDRAWN, null);
	}

	@Transactional
	public void reject(long eventId, long accountId, String answer) {
		decide(eventId, "REJECTED", answer.trim());
		history.add(eventId, accountId, Action.CHANGE_REJECTED, answer.trim());
	}

	/** Applies it whole, if it still fits. */
	@Transactional
	public void accept(long eventId, long accountId) {
		calendar.lockOpenings();
		lock(eventId);
		EventDetail event = catalog.eventDetail(eventId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		Change change = last(eventId).filter(c -> "PENDING".equals(c.status()))
				.orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "INVALID_STATE"));
		requireAllowed(event, change.starts().getFirst());
		requireFits(event, change.starts());
		calendar.requireVenueFree(event, change.starts());
		decide(eventId, "ACCEPTED", null);
		jdbc.sql("UPDATE event SET name = ? WHERE series_id = ?").params(change.name(), eventId).update();
		for (int i = 0; i < change.starts().size(); i++) {
			jdbc.sql("UPDATE event SET starts_at = ? WHERE id = ?")
					.params(Timestamp.from(change.starts().get(i)), event.functions().get(i).id()).update();
		}
		change.prices().forEach((zone, price) -> jdbc
				.sql("UPDATE event_zone SET price = ? WHERE zone_id = ? AND event_id IN (SELECT id FROM event WHERE series_id = ?)")
				.params(price, zone, eventId).update());
		history.add(eventId, accountId, Action.CHANGE_ACCEPTED, null);
	}

	/** When the event is cancelled there is nothing left to decide. */
	@Transactional
	public void drop(long eventId) {
		jdbc.sql("UPDATE change_request SET status = 'WITHDRAWN' WHERE event_id = ? AND status = 'PENDING'").param(eventId).update();
	}

	private void decide(long eventId, String status, String answer) {
		int decided = jdbc.sql("UPDATE change_request SET status = ?, answer = ? WHERE event_id = ? AND status = 'PENDING'")
				.params(status, answer, eventId).update();
		if (decided == 0) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
		}
	}

	private void lock(long eventId) {
		jdbc.sql("SELECT id FROM event WHERE series_id = ? ORDER BY id FOR UPDATE").param(eventId).query(Long.class).list();
	}

	private static void requireAllowed(EventDetail event, Instant newStart) {
		Instant now = Instant.now();
		Instant first = event.startsAt().isBefore(newStart) ? event.startsAt() : newStart;
		if (!"APPROVED".equals(event.status()) || event.reopened() || !now.isBefore(event.saleOpensAt())
				|| first.isBefore(now.plus(LATEST))) {
			throw new ApiException(HttpStatus.CONFLICT, "CHANGE_NOT_ALLOWED");
		}
	}

	private void requireFits(EventDetail event, List<Instant> starts) {
		List<FunctionInfo> functions = event.functions();
		if (starts.size() != functions.size()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FUNCTIONS");
		}
		calendar.requireValidWindow(event.saleOpensAt(), event.saleClosesAt(), starts.getFirst(), starts.size());
		calendar.requireValidFunctions(starts, event.durationMinutes());
	}

	private static Map<Long, BigDecimal> prices(String stored) {
		return Arrays.stream(stored.split(",")).map(pair -> pair.split("="))
				.collect(Collectors.toMap(pair -> Long.valueOf(pair[0]), pair -> new BigDecimal(pair[1]), (a, b) -> b, TreeMap::new));
	}

}
