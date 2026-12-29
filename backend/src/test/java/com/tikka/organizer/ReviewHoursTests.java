package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 111 to 113: an event takes its sale hours when it is sent to review. */
class ReviewHoursTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	/** Sells for two hours. */
	private EventBody taken;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		taken = validBody(newVenue());
	}

	private long draftOpening(long minutesAfterTheOther) {
		return draft(organizer(), validBody(newVenue()).withSaleOpensAt(taken.saleOpensAt().plus(minutesAfterTheOther, ChronoUnit.MINUTES)));
	}

	private MvcTestResult submit(long id) {
		Person owner = login(jdbc.queryForObject("SELECT a.email FROM event e JOIN account a ON a.id = e.organizer_id WHERE e.id = ?", String.class, id));
		return post(owner, "/api/organizer/events/{id}/submit", null, id);
	}

	private void assertTooClose(MvcTestResult result) {
		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_OPENING_TOO_CLOSE");
	}

	// Case 111
	@ParameterizedTest(name = "{0} minutes apart")
	@ValueSource(longs = { 0, 90, 149, -149 })
	void theHoursOfAnotherEventInReviewCannotBeSent(long minutes) {
		inReview(ana, taken);

		assertTooClose(submit(draftOpening(minutes)));
	}

	@ParameterizedTest(name = "{0} minutes apart")
	@ValueSource(longs = { 0, 149, -149 })
	void theHoursOfAnApprovedEventCannotBeSent(long minutes) {
		approved(ana, boss, taken);

		assertTooClose(submit(draftOpening(minutes)));
	}

	@ParameterizedTest(name = "{0} minutes apart")
	@ValueSource(longs = { 150, -150 })
	void thirtyMinutesFromTheOtherSaleIsEnough(long minutes) {
		inReview(ana, taken);

		assertThat(submit(draftOpening(minutes))).hasStatusOk();
	}

	@Test
	void draftsDoNotTakeHours() {
		draft(ana, taken);

		assertThat(submit(draftOpening(0))).hasStatusOk();
	}

	// Case 112
	@RepeatedTest(5)
	void ofTwoEventsSentAtOnceForTheSameHourExactlyOneGetsIn() throws Exception {
		List<Long> drafts = List.of(draftOpening(0), draftOpening(0));
		List<Person> owners = drafts.stream().map(id -> login(jdbc.queryForObject(
				"SELECT a.email FROM event e JOIN account a ON a.id = e.organizer_id WHERE e.id = ?", String.class, id))).toList();
		CyclicBarrier together = new CyclicBarrier(2);
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> answers = List.of(0, 1).stream().map(i -> pool.submit(() -> {
				together.await();
				return post(owners.get(i), "/api/organizer/events/{id}/submit", null, drafts.get(i)).getResponse().getStatus();
			})).toList();

			assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(200, 409);
		}
	}

	// Case 113
	@Test
	void aRejectedEventFreesItsHours() {
		long id = inReview(ana, taken);
		long waiting = draftOpening(0);
		assertTooClose(submit(waiting));

		assertThat(post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"No\"}", id)).hasStatusOk();

		assertThat(submit(waiting)).hasStatusOk();
	}

	@Test
	void anEventWithdrawnFromReviewFreesItsHours() {
		long id = inReview(ana, taken);
		long waiting = draftOpening(0);

		assertThat(post(ana, "/api/organizer/events/{id}/withdraw", null, id)).hasStatusOk();

		assertThat(submit(waiting)).hasStatusOk();
	}

	@Test
	void aSaleCannotBeReopenedInTheHoursOfAnEventInReview() {
		long closed = approved(ana, boss, validBody(newVenue()));
		saleOpenedAt(closed, Instant.now().minus(3, ChronoUnit.HOURS));
		inReview(ana, taken);
		String window = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}".formatted(taken.saleOpensAt(), taken.saleClosesAt());

		assertTooClose(post(ana, "/api/organizer/events/{id}/reopen", window, closed));
	}

}
