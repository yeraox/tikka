package com.tikka.admin;

import java.util.List;
import java.util.Set;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.EventHistory;
import com.tikka.catalog.EventHistory.Action;
import com.tikka.catalog.SaleCalendar;
import com.tikka.catalog.CatalogLookup.EventDetail;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The administrator's decisions on events. */
@Service
class EventReview {

	static final Set<String> STATUSES = Set.of("DRAFT", "IN_REVIEW", "REJECTED", "APPROVED", "CANCELLED");

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final CatalogLookup catalog;

	private final SaleCalendar calendar;

	private final EventHistory history;

	EventReview(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog, SaleCalendar calendar, EventHistory history) {
		this.history = history;
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
		this.calendar = calendar;
	}

	List<EventDetail> withStatus(String status) {
		return jdbc.sql("SELECT id FROM event WHERE status = ? AND main_id IS NULL ORDER BY sale_opens_at, id").param(status)
				.query(Long.class).list().stream().map(this::find).toList();
	}

	EventDetail find(long id) {
		return catalog.eventDetail(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

	EventDetail approve(long id, long by) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			EventDetail event = lockedInReview(id);
			calendar.requireFuture(event.saleOpensAt());
			calendar.requireStillFree(event);
			jdbc.sql("UPDATE event SET status = 'APPROVED', rejection_reason = NULL WHERE series_id = ?").param(id).update();
			history.add(id, by, Action.APPROVED, null);
		});
		return find(id);
	}

	EventDetail reject(long id, long by, String reason) {
		tx.executeWithoutResult(status -> {
			lockedInReview(id);
			jdbc.sql("UPDATE event SET status = 'REJECTED', rejection_reason = ? WHERE series_id = ?").params(reason.trim(), id)
					.update();
			history.add(id, by, Action.REJECTED, reason.trim());
		});
		return find(id);
	}

	private EventDetail lockedInReview(long id) {
		jdbc.sql("SELECT id FROM event WHERE series_id = ? ORDER BY id FOR UPDATE").param(id).query(Long.class).list();
		EventDetail event = find(id);
		if (!"IN_REVIEW".equals(event.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
		}
		return event;
	}

}
