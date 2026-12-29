package com.tikka.order;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What other modules may ask about the sales of an event, all its functions together, as PostgreSQL has them. */
@Component
public class EventSales {

	/** Paid tickets and what they brought in. {@code committed} also counts the ones being paid right now. */
	public record Sales(int sold, BigDecimal revenue, int committed) {
	}

	private final JdbcClient jdbc;

	EventSales(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Paid tickets of each function that has any, by its id. */
	public Map<Long, Integer> soldByFunction(long eventId) {
		Map<Long, Integer> sold = new HashMap<>();
		jdbc.sql("SELECT event_id, sum(quantity) FROM orders WHERE series_id = ? AND status = 'PAID' GROUP BY event_id")
				.param(eventId).query(rs -> {
					sold.put(rs.getLong(1), rs.getInt(2));
				});
		return sold;
	}

	/** What was sold in one zone of one function. */
	public record ZoneSales(long functionId, long zoneId, int sold, BigDecimal revenue, int capacity) {
	}

	/** Every zone of every function, with sales or without. */
	public List<ZoneSales> byZone(long eventId) {
		return jdbc.sql("""
				SELECT e.id, z.id, COALESCE(o.sold, 0), COALESCE(o.revenue, 0),
				       CASE WHEN z.type = 'SEATED' THEN (SELECT count(*) FROM seat s WHERE s.zone_id = z.id) ELSE ez.capacity END
				FROM event e JOIN event_zone ez ON ez.event_id = e.id JOIN zone z ON z.id = ez.zone_id
				LEFT JOIN (SELECT event_id, zone_id, sum(quantity) AS sold, sum(amount) AS revenue FROM orders
				           WHERE series_id = :event AND status = 'PAID' GROUP BY event_id, zone_id) o
				       ON o.event_id = e.id AND o.zone_id = z.id
				WHERE e.series_id = :event ORDER BY e.starts_at, z.id""")
				.param("event", eventId)
				.query((rs, i) -> new ZoneSales(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getBigDecimal(4), rs.getInt(5))).list();
	}

	public Sales of(long eventId) {
		return jdbc.sql("""
				SELECT COALESCE(sum(quantity) FILTER (WHERE status = 'PAID'), 0),
				       COALESCE(sum(amount) FILTER (WHERE status = 'PAID'), 0),
				       COALESCE(sum(quantity), 0)
				FROM orders WHERE series_id = ? AND status IN ('PAID', 'PENDING')""")
				.param(eventId)
				.query((rs, i) -> new Sales(rs.getInt(1), rs.getBigDecimal(2), rs.getInt(3)))
				.single();
	}

}
