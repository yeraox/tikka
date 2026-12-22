package com.tikka.catalog;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What other modules may ask the catalog: read-only facts about events, zones and seats. */
@Component
public class CatalogLookup {

	/** An approved event, as the sale needs it. */
	public record SaleInfo(long eventId, Instant saleOpensAt, int purchaseLimit) {
	}

	/** A zone of an event. {@code capacity} is only meaningful for general zones. */
	public record ZoneInfo(long zoneId, boolean seated, Integer capacity) {
	}

	/** A seat; {@code companionOfSeatId} is the accessible seat this one accompanies, if any. */
	public record SeatInfo(long id, String row, int number, double x, double y, boolean accessible,
			Long companionSeatId, Long companionOfSeatId) {
	}

	private static final String SEAT_COLUMNS = """
			SELECT s.id, s.row_label, s.number, s.x, s.y, s.accessible, s.companion_seat_id,
			       (SELECT a.id FROM seat a WHERE a.companion_seat_id = s.id) AS companion_of
			FROM seat s""";

	private final JdbcClient jdbc;

	CatalogLookup(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** The event if it exists and is approved. */
	public Optional<SaleInfo> approvedEvent(long eventId) {
		return jdbc.sql("SELECT sale_opens_at, purchase_limit FROM event WHERE id = ? AND status = 'APPROVED'")
				.param(eventId)
				.query((rs, i) -> new SaleInfo(eventId, rs.getTimestamp(1).toInstant(), rs.getInt(2)))
				.optional();
	}

	/** The zone if it is sold in that event. */
	public Optional<ZoneInfo> zoneOfEvent(long eventId, long zoneId) {
		return jdbc.sql("""
				SELECT z.type, ez.capacity FROM event_zone ez JOIN zone z ON z.id = ez.zone_id
				WHERE ez.event_id = ? AND ez.zone_id = ?""")
				.param(eventId).param(zoneId)
				.query((rs, i) -> new ZoneInfo(zoneId, "SEATED".equals(rs.getString(1)), (Integer) rs.getObject(2)))
				.optional();
	}

	/** The price of a place in that zone for that event. */
	public Optional<java.math.BigDecimal> priceOf(long eventId, long zoneId) {
		return jdbc.sql("SELECT price FROM event_zone WHERE event_id = ? AND zone_id = ?")
				.param(eventId).param(zoneId)
				.query(java.math.BigDecimal.class)
				.optional();
	}

	/** Every seat of the zone, in reading order. */
	public List<SeatInfo> seatsOfZone(long zoneId) {
		return jdbc.sql(SEAT_COLUMNS + " WHERE s.zone_id = ? ORDER BY s.row_label, s.number")
				.param(zoneId)
				.query(CatalogLookup::seat)
				.list();
	}

	/** The seats with those ids that belong to the zone. */
	public List<SeatInfo> seatsOfZone(long zoneId, List<Long> seatIds) {
		return jdbc.sql(SEAT_COLUMNS + " WHERE s.zone_id = :zone AND s.id IN (:ids) ORDER BY s.row_label, s.number")
				.param("zone", zoneId).param("ids", seatIds)
				.query(CatalogLookup::seat)
				.list();
	}

	private static SeatInfo seat(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new SeatInfo(rs.getLong("id"), rs.getString("row_label"), rs.getInt("number"), rs.getDouble("x"),
				rs.getDouble("y"), rs.getBoolean("accessible"), (Long) rs.getObject("companion_seat_id"),
				(Long) rs.getObject("companion_of"));
	}

}
