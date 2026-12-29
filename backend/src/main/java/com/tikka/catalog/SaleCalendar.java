package com.tikka.catalog;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.FunctionInfo;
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

	/** What each function after the first adds to it. */
	static final Duration MORE_PER_FUNCTION = Duration.ofMinutes(30);

	static final Duration LONGEST_OF_ALL = Duration.ofHours(4);

	/** From the end of a function to the start of the next one of the same event. */
	static final Duration BETWEEN_FUNCTIONS = Duration.ofMinutes(30);

	/** To set up and take down, between two events in the same venue. */
	static final Duration VENUE_MARGIN = Duration.ofHours(2);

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

	/** With several functions there is more to sell. */
	static Duration longestSale(int functions) {
		Duration longest = LONGEST_SALE.plus(MORE_PER_FUNCTION.multipliedBy(functions - 1L));
		return longest.compareTo(LONGEST_OF_ALL) > 0 ? LONGEST_OF_ALL : longest;
	}

	/** 400 {@code INVALID_DATES} or {@code SALE_TOO_LONG} unless the sale fits before the first function. */
	public void requireValidWindow(Instant opensAt, Instant closesAt, Instant firstStartsAt, int functions) {
		if (opensAt.isBefore(EARLIEST) || firstStartsAt.isBefore(EARLIEST) || firstStartsAt.isAfter(LATEST)
				|| !opensAt.isBefore(closesAt) || closesAt.isAfter(firstStartsAt.minus(CLOSED_BEFORE_EVENT))) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATES");
		}
		if (Duration.between(opensAt, closesAt).compareTo(longestSale(functions)) > 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "SALE_TOO_LONG");
		}
	}

	/** 400 {@code INVALID_FUNCTIONS} unless each function, in order, ends half an hour before the next one. */
	public void requireValidFunctions(List<Instant> starts, int durationMinutes) {
		Duration apart = Duration.ofMinutes(durationMinutes).plus(BETWEEN_FUNCTIONS);
		for (int i = 1; i < starts.size(); i++) {
			if (starts.get(i).isAfter(LATEST) || starts.get(i).isBefore(starts.get(i - 1).plus(apart))) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FUNCTIONS");
			}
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

	/**
	 * For an event asking for its hours: 409 {@code SALE_OPENING_TOO_CLOSE} if there are less than 30 minutes between its
	 * sale and another one, 409 {@code VENUE_BUSY} if there are less than two hours between one of its functions and
	 * another event in the same venue. Those of the events in review count too.
	 */
	public void requireFree(EventDetail event) {
		requireFree(event, List.of("APPROVED", "IN_REVIEW"));
	}

	/** The same against the approved events only: the last check before approving one. */
	public void requireStillFree(EventDetail event) {
		requireFree(event, List.of("APPROVED"));
	}

	private void requireFree(EventDetail event, List<String> statuses) {
		requireApart(event.id(), event.saleOpensAt(), event.saleClosesAt(), statuses);
		requireVenue(event.id(), event.venueId(), event.functions().stream().map(FunctionInfo::startsAt).toList(),
				event.durationMinutes(), statuses);
	}

	/** The new dates of an approved event, against everything that takes its venue. */
	void requireVenueFree(EventDetail event, List<Instant> starts) {
		requireVenue(event.id(), event.venueId(), starts, event.durationMinutes(), List.of("APPROVED", "IN_REVIEW"));
	}

	/** From when to when something is taken. */
	public record Taken(Instant startsAt, Instant endsAt) {
	}

	/** The sales between two moments, of the approved events and those in review but {@code except}. */
	public List<Taken> sales(Instant from, Instant to, long except) {
		return jdbc.sql("""
				SELECT sale_opens_at, sale_closes_at FROM event
				WHERE status IN ('APPROVED', 'IN_REVIEW') AND main_id IS NULL AND id <> ? AND sale_opens_at < ? AND sale_closes_at > ?
				ORDER BY sale_opens_at""")
				.params(except, Timestamp.from(to), Timestamp.from(from)).query(SaleCalendar::taken).list();
	}

	/** The same with the hours that a venue is in use, without the margin around them. */
	public List<Taken> venue(long venueId, Instant from, Instant to, long except) {
		return jdbc.sql("""
				SELECT starts_at, starts_at + duration_minutes * interval '1 minute' FROM event
				WHERE status IN ('APPROVED', 'IN_REVIEW') AND venue_id = ? AND series_id <> ? AND starts_at < ?
				  AND starts_at + duration_minutes * interval '1 minute' > ?
				ORDER BY starts_at""")
				.params(venueId, except, Timestamp.from(to), Timestamp.from(from)).query(SaleCalendar::taken).list();
	}

	private static Taken taken(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new Taken(rs.getTimestamp(1).toInstant(), rs.getTimestamp(2).toInstant());
	}

	/** For a sale that opens again: its venue is already its own. */
	public void requireSaleFree(long eventId, Instant opensAt, Instant closesAt) {
		requireApart(eventId, opensAt, closesAt, List.of("APPROVED", "IN_REVIEW"));
	}

	private void requireApart(long eventId, Instant opensAt, Instant closesAt, List<String> statuses) {
		jdbc.sql("""
				SELECT series_id FROM event
				WHERE status IN (:statuses) AND series_id <> :event AND sale_opens_at < :end AND sale_closes_at > :start
				ORDER BY sale_opens_at LIMIT 1""")
				.param("statuses", statuses).param("event", eventId)
				.param("end", Timestamp.from(closesAt.plus(BETWEEN_SALES))).param("start", Timestamp.from(opensAt.minus(BETWEEN_SALES)))
				.query(Long.class).optional().ifPresent(conflict -> refuse("SALE_OPENING_TOO_CLOSE", conflict));
	}

	private void requireVenue(long eventId, long venueId, List<Instant> starts, int durationMinutes, List<String> statuses) {
		for (Instant startsAt : starts) {
			Instant endsAt = startsAt.plus(Duration.ofMinutes(durationMinutes));
			jdbc.sql("""
					SELECT series_id FROM event
					WHERE status IN (:statuses) AND series_id <> :event AND venue_id = :venue
					  AND starts_at < :end AND starts_at + duration_minutes * interval '1 minute' > :start
					ORDER BY starts_at LIMIT 1""")
					.param("statuses", statuses).param("event", eventId).param("venue", venueId)
					.param("end", Timestamp.from(endsAt.plus(VENUE_MARGIN))).param("start", Timestamp.from(startsAt.minus(VENUE_MARGIN)))
					.query(Long.class).optional().ifPresent(conflict -> refuse("VENUE_BUSY", conflict));
		}
	}

	private static void refuse(String code, long conflict) {
		throw new ApiException(HttpStatus.CONFLICT, code, "conflictingEventId", conflict);
	}

}
