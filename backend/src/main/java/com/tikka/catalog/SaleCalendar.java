package com.tikka.catalog;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import com.tikka.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The rules about when an event can be sold: how long a sale lasts and how far apart the openings are. */
@Component
public class SaleCalendar {

	/** A sale is a rush of a few hours: if places are left, it is opened again. */
	static final Duration LONGEST_SALE = Duration.ofHours(12);

	static final Duration CLOSED_BEFORE_EVENT = Duration.ofHours(1);

	/** One lock for everything that sets an opening for good: each is compared with all the others, so they take turns. */
	private static final long OPENINGS_LOCK = 7_000_001L;

	private final JdbcClient jdbc;

	SaleCalendar(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** 400 {@code INVALID_DATES} or {@code SALE_TOO_LONG} unless the sale fits before the event. */
	public void requireValidWindow(Instant opensAt, Instant closesAt, Instant startsAt) {
		if (!opensAt.isBefore(closesAt) || closesAt.isAfter(startsAt.minus(CLOSED_BEFORE_EVENT))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATES");
		}
		if (Duration.between(opensAt, closesAt).compareTo(LONGEST_SALE) > 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "SALE_TOO_LONG");
		}
	}

	/** 409 {@code SALE_DATE_IN_PAST} unless the opening is still to come. */
	public void requireFuture(Instant opensAt) {
		if (!opensAt.isAfter(Instant.now())) {
			throw new ApiException(HttpStatus.CONFLICT, "SALE_DATE_IN_PAST");
		}
	}

	/** Takes the turn until the end of the transaction. Call it before locking the event, always in that order. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void lockOpenings() {
		jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(?)) locked").param(OPENINGS_LOCK).query(Integer.class).single();
	}

	/** 409 {@code SALE_OPENING_TOO_CLOSE} if another approved event opens less than an hour away. */
	public void requireApart(long eventId, Instant opensAt) {
		jdbc.sql("""
				SELECT id FROM event
				WHERE status = 'APPROVED' AND id <> ?
				  AND abs(extract(epoch FROM (sale_opens_at - ?))) < 3600
				ORDER BY id LIMIT 1""")
				.params(eventId, Timestamp.from(opensAt)).query(Long.class).optional().ifPresent(conflict -> {
					throw new ApiException(HttpStatus.CONFLICT, "SALE_OPENING_TOO_CLOSE", "conflictingEventId", conflict);
				});
	}

}
