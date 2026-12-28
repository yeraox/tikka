package com.tikka.order;

import java.math.BigDecimal;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What other modules may ask about the sales of an event, as PostgreSQL has them. */
@Component
public class EventSales {

	/** Paid tickets and what they brought in. {@code committed} also counts the ones being paid right now. */
	public record Sales(int sold, BigDecimal revenue, int committed) {
	}

	private final JdbcClient jdbc;

	EventSales(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Sales of(long eventId) {
		return jdbc.sql("""
				SELECT COALESCE(sum(quantity) FILTER (WHERE status = 'PAID'), 0),
				       COALESCE(sum(amount) FILTER (WHERE status = 'PAID'), 0),
				       COALESCE(sum(quantity), 0)
				FROM orders WHERE event_id = ? AND status IN ('PAID', 'PENDING')""")
				.param(eventId)
				.query((rs, i) -> new Sales(rs.getInt(1), rs.getBigDecimal(2), rs.getInt(3)))
				.single();
	}

}
