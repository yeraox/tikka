package com.tikka.catalog;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What has happened to each event, by whom and why. */
@Component
public class EventHistory {

	public enum Action {

		SUBMITTED, WITHDRAWN, APPROVED, REJECTED, REOPENED, CHANGE_ASKED, CHANGE_WITHDRAWN, CHANGE_ACCEPTED, CHANGE_REJECTED, CANCELLED

	}

	public record Entry(String action, String reason, String by, Instant at) {
	}

	private final JdbcClient jdbc;

	EventHistory(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void add(long eventId, long accountId, Action action, String reason) {
		jdbc.sql("INSERT INTO event_history (event_id, account_id, action, reason) VALUES (?, ?, ?, ?)")
				.params(eventId, accountId, action.name(), reason).update();
	}

	/** Oldest first. */
	public List<Entry> of(long eventId) {
		return jdbc.sql("""
				SELECT h.action, h.reason, a.email, h.at FROM event_history h JOIN account a ON a.id = h.account_id
				WHERE h.event_id = ? ORDER BY h.id""").param(eventId)
				.query((rs, i) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()))
				.list();
	}

}
