package com.tikka;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.jdbc.core.JdbcTemplate;

/** Arranges rows with SQL for tests. Nothing here verifies behavior. */
public class TestFixtures {

	private final JdbcTemplate jdbc;

	private Long organizerId;

	public TestFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public long venue(String name) {
		return jdbc.queryForObject("INSERT INTO venue (name) VALUES (?) RETURNING id", Long.class, name);
	}

	public long zone(long venueId, String name, String type) {
		return jdbc.queryForObject("INSERT INTO zone (venue_id, name, type) VALUES (?, ?, ?) RETURNING id",
				Long.class, venueId, name, type);
	}

	public long event(long venueId, String name, String status, Instant startsAt, Instant saleOpensAt) {
		return jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, status)
				VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
				venueId, organizer(), name, Timestamp.from(startsAt), Timestamp.from(saleOpensAt), status);
	}

	/** An approved event that starts in {@code daysFromNow} days, with sales already open. */
	public long approvedEvent(long venueId, String name, long daysFromNow) {
		Instant now = Instant.now();
		return event(venueId, name, "APPROVED", now.plus(daysFromNow, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
	}

	public long eventZone(long eventId, long zoneId, String price, Integer capacity) {
		return jdbc.queryForObject("""
				INSERT INTO event_zone (event_id, zone_id, price, capacity)
				VALUES (?, ?, ?, ?) RETURNING id""", Long.class, eventId, zoneId, new BigDecimal(price), capacity);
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
