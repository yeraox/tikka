package com.tikka.admin;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.tikka.account.AccountRoles;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.EventChanges;
import com.tikka.order.EventSales;
import com.tikka.order.SalesHealth;
import com.tikka.order.SalesHealth.Invariant;
import com.tikka.order.SalesHealth.Payments;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The whole site at a glance. Only for administrators (see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
class PanelController {

	record SaleView(long id, String name, Instant opensAt, Instant closesAt, int sold, int capacity) {
	}

	/** {@code outOfTime}: in review, and the hour of its sale has gone by. */
	record Summary(int inReview, int outOfTime, int changes, SaleView saleNow, SaleView nextSale, int soldToday, String revenueToday) {
	}

	record OrganizerView(long id, String email, String displayName, Instant lastSeenAt, Map<String, Integer> events) {
	}

	record ServiceView(String name, boolean up, long millis) {
	}

	record SystemView(Instant checkedAt, List<ServiceView> services, Payments payments, List<Invariant> invariants) {
	}

	private final JdbcClient jdbc;

	private final StringRedisTemplate redis;

	private final SalesHealth health;

	private final EventSales sales;

	private final CatalogLookup catalog;

	private final EventChanges changes;

	private final AccountRoles accounts;

	PanelController(JdbcClient jdbc, StringRedisTemplate redis, SalesHealth health, EventSales sales, CatalogLookup catalog,
			EventChanges changes, AccountRoles accounts) {
		this.jdbc = jdbc;
		this.redis = redis;
		this.health = health;
		this.sales = sales;
		this.catalog = catalog;
		this.changes = changes;
		this.accounts = accounts;
	}

	@GetMapping("/summary")
	Summary summary() {
		SalesHealth.Today today = health.today();
		return new Summary(count("status = 'IN_REVIEW'"), count("status = 'IN_REVIEW' AND sale_opens_at <= now()"),
				changes.pending().size(), sale("sale_opens_at <= now() AND sale_closes_at > now()"), sale("sale_opens_at > now()"),
				today.sold(), today.revenue().setScale(2).toPlainString());
	}

	private int count(String condition) {
		return jdbc.sql("SELECT count(*) FROM event WHERE main_id IS NULL AND " + condition).query(Integer.class).single();
	}

	private SaleView sale(String condition) {
		return jdbc.sql("SELECT id, name, sale_opens_at, sale_closes_at FROM event WHERE main_id IS NULL AND status = 'APPROVED' AND "
				+ condition + " ORDER BY sale_opens_at LIMIT 1")
				.query((rs, i) -> new SaleView(rs.getLong(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
						rs.getTimestamp(4).toInstant(), sales.of(rs.getLong(1)).sold(), catalog.capacityOf(rs.getLong(1))))
				.optional().orElse(null);
	}

	@GetMapping("/organizers")
	List<OrganizerView> organizers() {
		Map<Long, Map<String, Integer>> events = catalog.eventCountsByOrganizer();
		return accounts.organizers().stream().map(o -> new OrganizerView(o.id(), o.email(), o.displayName(), o.lastSeenAt(),
				events.getOrDefault(o.id(), Map.of()))).toList();
	}

	@GetMapping("/system")
	SystemView system() {
		return new SystemView(Instant.now(),
				List.of(check("PostgreSQL", () -> jdbc.sql("SELECT 1").query(Integer.class).single()),
						check("Redis", () -> redis.execute((RedisCallback<String>) connection -> connection.ping()))),
				health.payments(), health.invariants());
	}

	private static ServiceView check(String name, Supplier<?> call) {
		long started = System.nanoTime();
		boolean up;
		try {
			up = call.get() != null;
		}
		catch (RuntimeException e) {
			up = false;
		}
		return new ServiceView(name, up, (System.nanoTime() - started) / 1_000_000);
	}

}
