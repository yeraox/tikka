package com.tikka.admin;

import java.util.List;
import java.util.Set;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventDetail;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The administrator's decisions on events. */
@Service
class EventReview {

	static final Set<String> STATUSES = Set.of("DRAFT", "IN_REVIEW", "REJECTED", "APPROVED");

	/** One lock for every approval: they compare an event with all the others, so they take turns. */
	private static final long APPROVAL_LOCK = 7_000_001L;

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final CatalogLookup catalog;

	EventReview(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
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
			jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(?)) locked").param(APPROVAL_LOCK).query(Integer.class).single();
			EventDetail event = lockedInReview(id);
			Long conflict = jdbc.sql("""
					SELECT id FROM event
					WHERE status = 'APPROVED' AND id <> ?
					  AND abs(extract(epoch FROM (sale_opens_at - ?))) < 3600
					ORDER BY id LIMIT 1""")
					.params(id, java.sql.Timestamp.from(event.saleOpensAt())).query(Long.class).optional().orElse(null);
			if (conflict != null) {
				throw new ApiException(HttpStatus.CONFLICT, "SALE_OPENING_TOO_CLOSE", "conflictingEventId", conflict);
			}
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
