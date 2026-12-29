package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.sql.DataSource;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11: two changes to the sales at the same time never break the rules. Found by mutation testing. */
class ConcurrentSaleChangesTests extends ManagementApiTest {

	@Autowired
	private DataSource dataSource;

	/** A sale of two hours that closed those hours ago. */
	private long closedSale(Person organizer, Person admin, int hoursAgo) {
		long id = approved(organizer, admin, validBody(newVenue()));
		Instant now = Instant.now();
		fixtures.saleWindow(id, now.minus(hoursAgo + 2, ChronoUnit.HOURS), now.minus(hoursAgo, ChronoUnit.HOURS));
		return id;
	}

	@RepeatedTest(5)
	void ofTwoSimultaneousReopeningsOfCloseHoursExactlyOneSucceeds() throws Exception {
		Person ana = organizer();
		Person boss = admin();
		List<Long> events = List.of(closedSale(ana, boss, 1), closedSale(ana, boss, 5));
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

	// Case 70
	/** The approved sale opens those minutes after the reopened one, and both last two hours. */
	@ParameterizedTest(name = "opening {0} minutes apart")
	@ValueSource(longs = { 0, 100, 149, -149 })
	void ofAReopeningAndAnApprovalOfCloseSalesAtTheSameTimeExactlyOneSucceeds(long minutesApart) throws Exception {
		Person ana = organizer();
		Person boss = admin();
		Venue venue = newVenue();
		Instant base = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		CyclicBarrier together = new CyclicBarrier(2);

		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			for (int round = 0; round < 5; round++) {
				Instant opens = base.plus(round, ChronoUnit.DAYS);
				long closed = closedSale(ana, boss, 1 + 4 * round);
				long inReview = inReview(ana, validBody(venue).withSaleOpensAt(opens.plus(minutesApart, ChronoUnit.MINUTES)));
				String window = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}"
						.formatted(opens, opens.plus(2, ChronoUnit.HOURS));

				Future<MvcTestResult> reopening = pool.submit(() -> {
					together.await();
					return post(ana, "/api/organizer/events/{id}/reopen", window, closed);
				});
				Future<MvcTestResult> approval = pool.submit(() -> {
					together.await();
					return post(boss, "/api/admin/events/{id}/approve", null, inReview);
				});

				List<MvcTestResult> results = List.of(reopening.get(), approval.get());
				assertThat(results).as("round %d", round).extracting(result -> result.getResponse().getStatus())
						.containsExactlyInAnyOrder(200, 409);
				assertThat(results).filteredOn(result -> result.getResponse().getStatus() == 409)
						.allSatisfy(result -> assertThat(code(result)).isEqualTo("SALE_OPENING_TOO_CLOSE"));
			}
		}
	}

}
