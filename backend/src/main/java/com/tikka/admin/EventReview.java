package com.tikka.admin;

import java.util.List;
import java.util.Set;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.SaleCalendar;
import com.tikka.catalog.CatalogLookup.EventDetail;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The administrator's decisions on events. */
@Service
class EventReview {

	static final Set<String> STATUSES = Set.of("DRAFT", "IN_REVIEW", "REJECTED", "APPROVED");

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final CatalogLookup catalog;

	private final SaleCalendar calendar;

	EventReview(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog, SaleCalendar calendar) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
		this.calendar = calendar;
	}

	List<EventDetail> withStatus(String status) {
		return jdbc.sql("SELECT id FROM event WHERE status = ? ORDER BY sale_opens_at, id").param(status)
				.query(Long.class).list().stream().map(this::find).toList();
	}

	EventDetail find(long id) {
		return catalog.eventDetail(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

	EventDetail approve(long id) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			EventDetail event = lockedInReview(id);
			calendar.requireFuture(event.saleOpensAt());
			calendar.requireApart(id, event.saleOpensAt(), event.saleClosesAt());
			jdbc.sql("UPDATE event SET status = 'APPROVED', rejection_reason = NULL WHERE id = ?").param(id).update();
		});
		return find(id);
	}

	EventDetail reject(long id, String reason) {
		tx.executeWithoutResult(status -> {
			lockedInReview(id);
			jdbc.sql("UPDATE event SET status = 'REJECTED', rejection_reason = ? WHERE id = ?").params(reason.trim(), id)
					.update();
		});
		return find(id);
	}

	private EventDetail lockedInReview(long id) {
		jdbc.sql("SELECT id FROM event WHERE id = ? FOR UPDATE").param(id).query(Long.class).optional();
		EventDetail event = find(id);
		if (!"IN_REVIEW".equals(event.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
		}
		return event;
	}

}
