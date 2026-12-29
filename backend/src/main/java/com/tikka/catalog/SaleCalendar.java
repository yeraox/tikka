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

/** The rules about when an event can be sold: how long a sale lasts, and that there is one at a time. */
@Component
public class SaleCalendar {

	/** A sale is a short rush: if places are left, it is opened again. */
	static final Duration LONGEST_SALE = Duration.ofHours(2);

	/** From the closing of a sale to the opening of the next one. */
	static final Duration BETWEEN_SALES = Duration.ofMinutes(30);

	private static final Instant EARLIEST = Instant.parse("2000-01-01T00:00:00Z");

	private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");

	static final Duration CLOSED_BEFORE_EVENT = Duration.ofHours(1);

	/** One lock for everything that sets the hours of a sale for good: each is compared with all the others, so they take turns. */
	private static final long OPENINGS_LOCK = 7_000_001L;

	private final JdbcClient jdbc;

	SaleCalendar(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** 400 {@code INVALID_DATES} or {@code SALE_TOO_LONG} unless the sale fits before the event. */
	public void requireValidWindow(Instant opensAt, Instant closesAt, Instant startsAt) {
		if (opensAt.isBefore(EARLIEST) || startsAt.isBefore(EARLIEST) || startsAt.isAfter(LATEST)
				|| !opensAt.isBefore(closesAt) || closesAt.isAfter(startsAt.minus(CLOSED_BEFORE_EVENT))) {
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

	/** 409 {@code SALE_OPENING_TOO_CLOSE} if there are less than 30 minutes between this sale and that of another approved event. */
	public void requireApart(long eventId, Instant opensAt, Instant closesAt) {
		jdbc.sql("""
				SELECT id FROM event
				WHERE status = 'APPROVED' AND id <> ?
				  AND sale_opens_at < ? AND sale_closes_at > ?
				ORDER BY sale_opens_at LIMIT 1""")
				.params(eventId, Timestamp.from(closesAt.plus(BETWEEN_SALES)), Timestamp.from(opensAt.minus(BETWEEN_SALES)))
				.query(Long.class).optional().ifPresent(conflict -> {
					throw new ApiException(HttpStatus.CONFLICT, "SALE_OPENING_TOO_CLOSE", "conflictingEventId", conflict);
				});
	}

}
