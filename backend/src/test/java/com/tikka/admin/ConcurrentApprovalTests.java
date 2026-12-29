package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Case 35, and phase 11, case 70: two approvals at the same moment of sales that overlap or are too close: exactly one wins. */
class ConcurrentApprovalTests extends ManagementApiTest {

	// Case 70
	/** Sales of two hours: the second one opens those minutes after the first one. */
	@ParameterizedTest(name = "opening {0} minutes apart")
	@ValueSource(longs = { 10, 100, 149 })
	void ofTwoSimultaneousApprovalsOfCloseSalesExactlyOneSucceeds(long minutesApart) throws Exception {
		Person ana = organizer();
		Person boss = admin();
		Person otherBoss = admin();
		Venue venue = newVenue();
		Instant base = Instant.now().plus(40, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 8; round++) {
				Instant opens = base.plus(round * 5L, ChronoUnit.DAYS);
				long first = inReview(ana, validBody(venue).withSaleOpensAt(opens).withStartsAt(opens.plus(20, ChronoUnit.DAYS)));
				long second = inReviewWithTakenHours(ana, validBody(venue).withSaleOpensAt(opens.plus(minutesApart, ChronoUnit.MINUTES))
						.withStartsAt(opens.plus(21, ChronoUnit.DAYS)));
				CountDownLatch go = new CountDownLatch(1);
				List<Future<MvcTestResult>> answers = new ArrayList<>();
				for (var attempt : List.of(new Object[] { boss, first }, new Object[] { otherBoss, second })) {
					Callable<MvcTestResult> call = () -> {
						go.await();
						return post((Person) attempt[0], "/api/admin/events/{id}/approve", null, attempt[1]);
					};
					answers.add(pool.submit(call));
				}
				go.countDown();
				List<Integer> statuses = new ArrayList<>();
				for (Future<MvcTestResult> answer : answers) {
					MvcTestResult result = answer.get(60, TimeUnit.SECONDS);
					statuses.add(result.getResponse().getStatus());
					if (result.getResponse().getStatus() == 409) {
						assertThat(code(result)).isEqualTo("SALE_OPENING_TOO_CLOSE");
					}
				}

				assertThat(statuses).as("round %d", round).containsExactlyInAnyOrder(200, 409);
				assertThat(ids(get(boss, "/api/admin/events?status=APPROVED")).stream()
						.filter(id -> id == first || id == second)).as("round %d approved events", round).hasSize(1);
			}
		}
		finally {
			pool.shutdownNow();
		}
	}

}
