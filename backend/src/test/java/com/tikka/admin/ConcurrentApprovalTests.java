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
import org.junit.jupiter.api.Test;

/** Case 35: two approvals of events with openings too close together at the same moment: exactly one wins. */
class ConcurrentApprovalTests extends ManagementApiTest {

	@Test
	void ofTwoSimultaneousApprovalsOfCloseOpeningsExactlyOneSucceeds() throws Exception {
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
				long second = inReview(ana, validBody(venue).withSaleOpensAt(opens.plus(10, ChronoUnit.MINUTES))
						.withStartsAt(opens.plus(21, ChronoUnit.DAYS)));
				CountDownLatch go = new CountDownLatch(1);
				List<Future<Integer>> answers = new ArrayList<>();
				for (var attempt : List.of(new Object[] { boss, first }, new Object[] { otherBoss, second })) {
					Callable<Integer> call = () -> {
						go.await();
						return post((Person) attempt[0], "/api/admin/events/{id}/approve", null, attempt[1])
								.getResponse().getStatus();
					};
					answers.add(pool.submit(call));
				}
				go.countDown();
				List<Integer> statuses = new ArrayList<>();
				for (Future<Integer> answer : answers) {
					statuses.add(answer.get(60, TimeUnit.SECONDS));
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
