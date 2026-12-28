package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11: two changes to the sales at the same time never break the rules. Found by mutation testing. */
class ConcurrentSaleChangesTests extends ManagementApiTest {

	@Autowired
	private DataSource dataSource;

	private long closedSale(Person organizer, Person admin) {
		long id = approved(organizer, admin, validBody(newVenue()));
		Instant now = Instant.now();
		fixtures.saleWindow(id, now.minus(5, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));
		return id;
	}

	@RepeatedTest(5)
	void ofTwoSimultaneousReopeningsOfCloseHoursExactlyOneSucceeds() throws Exception {
		Person ana = organizer();
		Person boss = admin();
		List<Long> events = List.of(closedSale(ana, boss), closedSale(ana, boss));
		Instant opens = Instant.now().plus(2, ChronoUnit.DAYS);
		String window = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}".formatted(opens, opens.plus(2, ChronoUnit.HOURS));
		CyclicBarrier together = new CyclicBarrier(2);

		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> answers = events.stream().map(id -> pool.submit(() -> {
				together.await();
				return post(ana, "/api/organizer/events/{id}/reopen", window, id).getResponse().getStatus();
			})).toList();

			assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(200, 409);
		}
	}

	@Test
	void anEditWaitsForThePurchaseInCourseAndThenSeesIt() throws Exception {
		Person ana = organizer();
		Venue venue = newVenue();
		EventBody body = validBody(venue);
		long event = approved(ana, admin(), body);

		try (Connection purchase = dataSource.getConnection(); ExecutorService pool = Executors.newSingleThreadExecutor()) {
			purchase.setAutoCommit(false);
			try (var insert = purchase.prepareStatement("""
					INSERT INTO orders (id, account_id, reservation_id, event_id, zone_id, quantity, amount, status, attempt,
					                    card_last4, card_fingerprint)
					VALUES (?, ?, ?, ?, ?, 1, 20, 'PENDING', 1, '4242', 'print')""")) {
				insert.setObject(1, UUID.randomUUID());
				insert.setLong(2, ana.id());
				insert.setObject(3, UUID.randomUUID());
				insert.setLong(4, event);
				insert.setLong(5, venue.general());
				insert.executeUpdate();
			}
			Future<MvcTestResult> edit = pool.submit(
					() -> put(ana, "/api/organizer/events/{id}", body.withName("Changed").json(), event));
			TimeUnit.MILLISECONDS.sleep(700);
			purchase.commit();

			assertThat(edit.get()).hasStatus(409);
			assertThat(code(edit.get())).isEqualTo("EVENT_HAS_SALES");
		}
		assertThat(text(get(ana, "/api/organizer/events/{id}", event), "$.name")).isEqualTo(body.name());
	}

}
