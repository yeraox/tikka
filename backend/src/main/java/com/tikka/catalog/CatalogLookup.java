package com.tikka.catalog;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may ask the catalog: read-only facts about events, zones and seats. */
@Component
public class CatalogLookup {

	/** An approved event, as the sale needs it. */
	public record SaleInfo(long eventId, Instant saleOpensAt, Instant saleClosesAt, int purchaseLimit) {
	}

	/** A zone of an event. {@code capacity} is only meaningful for general zones. */
	public record ZoneInfo(long zoneId, boolean seated, Integer capacity) {
	}

	/** A zone sold in an event, with what it costs and its capacity (general zones). */
	public record EventZoneInfo(long zoneId, String name, boolean seated, java.math.BigDecimal price, Integer capacity) {
	}

	/** A zone of a venue. */
	public record VenueZone(long id, String name, String type) {
	}

	/** A venue and its zones. */
	public record VenueInfo(long id, String name, String type, List<String> categories, List<VenueZone> zones) {
	}

	/** A zone of an event as an organizer or administrator sees it. */
	public record ZoneDetail(long zoneId, String zoneName, String type, java.math.BigDecimal price, Integer capacity) {
	}

	/** One of the dates of an event. */
	public record FunctionInfo(long id, Instant startsAt) {
	}

	/** An event in any status, with its organizer, zones and functions; {@code startsAt} is that of the first one. */
	public record EventDetail(long id, String name, long venueId, String venueName, String status, Instant startsAt, int durationMinutes,
			Instant saleOpensAt, Instant saleClosesAt, int purchaseLimit, String rejectionReason, String category, long organizerId,
			String organizerEmail, String cover, boolean reopened, String cancellationReason, List<ZoneDetail> zones, List<FunctionInfo> functions) {
	}

	/** A seat; those of a row in the same {@code block} have no aisle between them; {@code companionOfSeatId} is the accessible seat this one accompanies, if any. */
	public record SeatInfo(long id, String row, int number, int block, double x, double y, boolean accessible,
			Long companionSeatId, Long companionOfSeatId) {
	}

	private static final String SEAT_COLUMNS = """
			SELECT s.id, s.row_label, s.number, s.block, s.x, s.y, s.accessible, s.companion_seat_id,
			       (SELECT a.id FROM seat a WHERE a.companion_seat_id = s.id) AS companion_of
			FROM seat s""";

	private final JdbcClient jdbc;

	CatalogLookup(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** The event if it exists and is approved. */
	public Optional<SaleInfo> approvedEvent(long eventId) {
		return jdbc.sql("SELECT sale_opens_at, sale_closes_at, purchase_limit FROM event WHERE id = ? AND status = 'APPROVED'")
				.param(eventId)
				.query((rs, i) -> new SaleInfo(eventId, rs.getTimestamp(1).toInstant(), rs.getTimestamp(2).toInstant(),
						rs.getInt(3)))
				.optional();
	}

	/** The same, and it stays so until the end of the transaction: whoever wants to cancel it waits. */
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<SaleInfo> approvedEventForUpdate(long eventId) {
		jdbc.sql("SELECT id FROM event WHERE id = ? FOR SHARE").param(eventId).query(Long.class).optional();
		return approvedEvent(eventId);
	}

	/** How many events each organizer has in each status. */
	public Map<Long, Map<String, Integer>> eventCountsByOrganizer() {
		Map<Long, Map<String, Integer>> counts = new HashMap<>();
		jdbc.sql("SELECT organizer_id, status, count(*) FROM event WHERE main_id IS NULL GROUP BY organizer_id, status").query(rs -> {
			counts.computeIfAbsent(rs.getLong(1), id -> new HashMap<>()).put(rs.getString(2), rs.getInt(3));
		});
		return counts;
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

	/** Every zone sold in the event, by zone id. */
	public List<EventZoneInfo> zonesOfEvent(long eventId) {
		return jdbc.sql("""
				SELECT z.id, z.name, z.type, ez.price, ez.capacity FROM event_zone ez JOIN zone z ON z.id = ez.zone_id
				WHERE ez.event_id = ? ORDER BY z.id""")
				.param(eventId)
				.query((rs, i) -> new EventZoneInfo(rs.getLong(1), rs.getString(2), "SEATED".equals(rs.getString(3)),
						rs.getBigDecimal(4), (Integer) rs.getObject(5)))
				.list();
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
		return new SeatInfo(rs.getLong("id"), rs.getString("row_label"), rs.getInt("number"), rs.getInt("block"), rs.getDouble("x"),
				rs.getDouble("y"), rs.getBoolean("accessible"), (Long) rs.getObject("companion_seat_id"),
				(Long) rs.getObject("companion_of"));
	}

	// ------------------------------------------------------------------ venues and events of any status

	/** The predefined venues, with their zones. */
	public List<VenueInfo> venues() {
		return jdbc.sql("SELECT id, name, type FROM venue ORDER BY id")
				.query((rs, i) -> new VenueInfo(rs.getLong(1), rs.getString(2), rs.getString(3),
						VenueRules.categoriesOf(rs.getString(3)), zonesOfVenue(rs.getLong(1))))
				.list();
	}

	/** The zones of a venue (empty if there is no such venue). */
	public List<VenueZone> zonesOfVenue(long venueId) {
		return jdbc.sql("SELECT id, name, type FROM zone WHERE venue_id = ? ORDER BY id")
				.param(venueId)
				.query((rs, i) -> new VenueZone(rs.getLong(1), rs.getString(2), rs.getString(3)))
				.list();
	}

	/** The kind of venue, if it exists. */
	public Optional<String> venueType(long venueId) {
		return jdbc.sql("SELECT type FROM venue WHERE id = ?").param(venueId).query(String.class).optional();
	}

	/** An approved event still to come, as the public catalogue lists it: its next function, and the ids of all the ones left. */
	public record UpcomingEvent(long id, String name, Instant startsAt, Instant lastStartsAt, List<Long> functionIds, Instant saleOpensAt,
			Instant saleClosesAt, String category, String cover, long venueId, String venueName, String venueType) {
	}

	/** The functions of the event that {@code eventId} is one of, in order. */
	public List<FunctionInfo> functionsOf(long eventId) {
		return jdbc.sql("""
				SELECT id, starts_at FROM event WHERE series_id = (SELECT series_id FROM event WHERE id = ?)
				ORDER BY starts_at, id""")
				.param(eventId).query((rs, i) -> new FunctionInfo(rs.getLong(1), rs.getTimestamp(2).toInstant())).list();
	}

	/** Approved events that have not started yet, soonest first; those whose sale is over go last, and leave after a day. */
	public List<UpcomingEvent> upcomingEvents() {
		return jdbc.sql("""
				SELECT * FROM (
				    SELECT DISTINCT ON (e.series_id) e.id, e.name, e.starts_at, e.sale_opens_at, e.sale_closes_at, e.category, e.cover,
				           v.id AS venue_id, v.name AS venue_name, v.type,
				           max(e.starts_at) OVER functions AS last_starts_at,
				           string_agg(e.id::text, ',') OVER functions AS function_ids
				    FROM event e JOIN venue v ON v.id = e.venue_id
				    WHERE e.status = 'APPROVED' AND e.starts_at > now() AND e.sale_closes_at > now() - interval '24 hours'
				    WINDOW functions AS (PARTITION BY e.series_id)
				    ORDER BY e.series_id, e.starts_at, e.id) next
				ORDER BY sale_closes_at <= now(), starts_at, id""")
				.query((rs, i) -> new UpcomingEvent(rs.getLong("id"), rs.getString("name"), rs.getTimestamp("starts_at").toInstant(),
						rs.getTimestamp("last_starts_at").toInstant(),
						Arrays.stream(rs.getString("function_ids").split(",")).map(Long::valueOf).toList(),
						rs.getTimestamp("sale_opens_at").toInstant(), rs.getTimestamp("sale_closes_at").toInstant(),
						rs.getString("category"), rs.getString("cover"), rs.getLong("venue_id"), rs.getString("venue_name"), rs.getString("type")))
				.list();
	}

	/** Ids of the seats of a seated zone. */
	public List<Long> seatIdsOfZone(long zoneId) {
		return jdbc.sql("SELECT id FROM seat WHERE zone_id = ?").param(zoneId).query(Long.class).list();
	}

	/** Every place on sale in all the functions of the event: the seats of its numbered zones and the capacity of the general ones. */
	public int capacityOf(long eventId) {
		return jdbc.sql("""
				SELECT COALESCE(sum(CASE WHEN z.type = 'SEATED' THEN (SELECT count(*) FROM seat s WHERE s.zone_id = z.id)
				                         ELSE COALESCE(ez.capacity, 0) END), 0)
				FROM event_zone ez JOIN zone z ON z.id = ez.zone_id JOIN event e ON e.id = ez.event_id WHERE e.series_id = ?""")
				.param(eventId).query(Integer.class).single();
	}

	/** The event whatever its status. A function other than the first is not an event of its own. */
	public Optional<EventDetail> eventDetail(long eventId) {
		return jdbc.sql(EVENT_COLUMNS + " WHERE e.id = ? AND e.main_id IS NULL").param(eventId).query(CatalogLookup::event).optional()
				.map(this::withZones);
	}

	/** Ids of the events of an organizer, any status, oldest first. */
	public List<Long> eventIdsOfOrganizer(long organizerId) {
		return jdbc.sql("SELECT id FROM event WHERE organizer_id = ? AND main_id IS NULL ORDER BY id").param(organizerId)
				.query(Long.class).list();
	}

	private static final String EVENT_COLUMNS = """
			SELECT e.id, e.name, e.venue_id, v.name AS venue_name, e.status, e.starts_at, e.duration_minutes, e.sale_opens_at, e.sale_closes_at,
			       e.purchase_limit, e.rejection_reason, e.category, e.organizer_id, a.email, e.cover, e.reopened, e.cancellation_reason
			FROM event e JOIN venue v ON v.id = e.venue_id JOIN account a ON a.id = e.organizer_id""";

	private static EventDetail event(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		return new EventDetail(rs.getLong("id"), rs.getString("name"), rs.getLong("venue_id"),
				rs.getString("venue_name"), rs.getString("status"), rs.getTimestamp("starts_at").toInstant(), rs.getInt("duration_minutes"),
				rs.getTimestamp("sale_opens_at").toInstant(), rs.getTimestamp("sale_closes_at").toInstant(), rs.getInt("purchase_limit"),
				rs.getString("rejection_reason"), rs.getString("category"), rs.getLong("organizer_id"), rs.getString("email"),
				rs.getString("cover"), rs.getBoolean("reopened"), rs.getString("cancellation_reason"), List.of(), List.of());
	}

	private EventDetail withZones(EventDetail e) {
		List<ZoneDetail> zones = jdbc.sql("""
				SELECT z.id, z.name, z.type, ez.price, ez.capacity FROM event_zone ez JOIN zone z ON z.id = ez.zone_id
				WHERE ez.event_id = ? ORDER BY z.id""")
				.param(e.id())
				.query((rs, i) -> new ZoneDetail(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
						(Integer) rs.getObject(5)))
				.list();
		return new EventDetail(e.id(), e.name(), e.venueId(), e.venueName(), e.status(), e.startsAt(), e.durationMinutes(),
				e.saleOpensAt(), e.saleClosesAt(), e.purchaseLimit(), e.rejectionReason(), e.category(), e.organizerId(), e.organizerEmail(),
				e.cover(), e.reopened(), e.cancellationReason(), zones, functionsOf(e.id()));
	}

}
