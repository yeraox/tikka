package com.tikka.order;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** How the sale is going as a whole: money of the day, payments that need attention and rules that must never break. */
@Component
public class SalesHealth {

	public record Today(int sold, BigDecimal revenue) {
	}

	/** {@code unanswered}: today's orders given up without an answer from the processor, and those waiting for over two minutes. */
	public record Payments(int inProgress, int unanswered, int declinedToday, int refundedToday) {
	}

	/** {@code broken}: how many cases break the rule. */
	public record Invariant(String rule, int broken) {
	}

	private static final String TODAY = "(date_trunc('day', now() AT TIME ZONE 'Europe/Madrid') AT TIME ZONE 'Europe/Madrid')";

	/** The same as load-test/check-invariants.sql, which the load tests end with. */
	private static final Map<String, String> RULES = new LinkedHashMap<>();

	static {
		RULES.put("SEAT_SOLD_ONCE", "SELECT 1 FROM order_seat WHERE active GROUP BY event_id, seat_id HAVING count(*) > 1");
		RULES.put("ONE_TICKET_PER_SEAT", """
				SELECT 1 FROM ticket t JOIN orders o ON o.id = t.order_id
				WHERE t.seat_id IS NOT NULL AND o.status = 'PAID' GROUP BY o.event_id, t.seat_id HAVING count(*) > 1""");
		RULES.put("ZONE_WITHIN_CAPACITY", """
				SELECT 1 FROM orders o JOIN event_zone ez ON ez.event_id = o.event_id AND ez.zone_id = o.zone_id
				WHERE ez.capacity IS NOT NULL AND o.status IN ('PENDING', 'PAID')
				GROUP BY o.event_id, o.zone_id, ez.capacity HAVING sum(o.quantity) > ez.capacity""");
		RULES.put("TICKETS_MATCH_ORDER", """
				SELECT 1 FROM orders o LEFT JOIN ticket t ON t.order_id = o.id
				WHERE o.status = 'PAID' GROUP BY o.id, o.quantity HAVING count(t.id) <> o.quantity""");
		RULES.put("NO_TICKETS_UNPAID", "SELECT 1 FROM ticket t JOIN orders o ON o.id = t.order_id WHERE o.status <> 'PAID'");
		RULES.put("ONE_PURCHASE_PER_EVENT", """
				SELECT 1 FROM orders WHERE status IN ('PENDING', 'PAID') GROUP BY account_id, series_id HAVING count(*) > 1""");
		RULES.put("CARD_WITHIN_LIMIT", """
				SELECT 1 FROM orders o JOIN event e ON e.id = o.series_id WHERE o.status IN ('PENDING', 'PAID')
				GROUP BY o.card_fingerprint, o.series_id, e.purchase_limit HAVING sum(o.quantity) > e.purchase_limit""");
		RULES.put("ONE_SALE_AT_A_TIME", """
				SELECT 1 FROM event a JOIN event b ON a.series_id < b.series_id
				 AND tstzrange(a.sale_opens_at, a.sale_closes_at) && tstzrange(b.sale_opens_at, b.sale_closes_at)
				WHERE a.status = 'APPROVED' AND b.status = 'APPROVED'""");
	}

	private final JdbcClient jdbc;

	SalesHealth(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Today today() {
		return jdbc.sql("SELECT COALESCE(sum(quantity), 0), COALESCE(sum(amount), 0) FROM orders WHERE status = 'PAID' AND created_at >= " + TODAY)
				.query((rs, i) -> new Today(rs.getInt(1), rs.getBigDecimal(2))).single();
	}

	public Payments payments() {
		return jdbc.sql("""
				SELECT count(*) FILTER (WHERE status = 'PENDING'),
				       count(*) FILTER (WHERE status = 'PENDING' AND created_at < now() - interval '2 minutes'
				                          OR status = 'EXPIRED' AND updated_at >= %1$s),
				       count(*) FILTER (WHERE status = 'FAILED' AND updated_at >= %1$s),
				       count(*) FILTER (WHERE status = 'REFUNDED' AND updated_at >= %1$s)
				FROM orders""".formatted(TODAY))
				.query((rs, i) -> new Payments(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4))).single();
	}

	public List<Invariant> invariants() {
		return RULES.entrySet().stream().map(rule -> new Invariant(rule.getKey(),
				jdbc.sql("SELECT count(*) FROM (" + rule.getValue() + ") broken").query(Integer.class).single())).toList();
	}

}
