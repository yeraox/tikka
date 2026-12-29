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
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 116 and 117: taking an event back from review, and deleting it. */
class WithdrawAndDeleteTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	private MvcTestResult withdraw(Person who, long id) {
		return post(who, "/api/organizer/events/{id}/withdraw", null, id);
	}

	private MvcTestResult remove(Person who, long id) {
		return delete(who, "/api/organizer/events/{id}", id);
	}

	private void assertRefused(MvcTestResult result, int status, String code) {
		assertThat(result).hasStatus(status);
		assertThat(code(result)).isEqualTo(code);
	}

	// ---------------------------------------------------------------- case 116

	@Test
	void anEventInReviewGoesBackToDraftAndCanBeEdited() {
		long id = inReview(ana, venue);

		MvcTestResult result = withdraw(ana, id);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.status")).isEqualTo("DRAFT");
		assertThat(put(ana, "/api/organizer/events/{id}", validBody(venue).withName("Fixed").json(), id)).hasStatusOk();
		assertRefused(post(boss, "/api/admin/events/{id}/approve", null, id), 409, "INVALID_STATE");
	}

	@Test
	void itCanBeTakenBackEvenIfItsSaleHourHasPassed() {
		long id = inReview(ana, venue);
		saleOpenedAt(id, Instant.now().minus(1, ChronoUnit.HOURS));

		assertThat(withdraw(ana, id)).hasStatusOk();
	}

	@Test
	void onlyWhatIsInReviewCanBeTakenBack() {
		for (long id : new long[] { draft(ana, venue), rejected(ana, boss, venue), approved(ana, boss, validBody(venue)) }) {
			String before = statusOf(ana, id);
			assertRefused(withdraw(ana, id), 409, "INVALID_STATE");
			assertThat(statusOf(ana, id)).isEqualTo(before);
		}
	}

	@Test
	void theEventOfAnotherOrganizerCannotBeTakenBack() {
		long id = inReview(ana, venue);

		assertRefused(withdraw(organizer(), id), 404, "EVENT_NOT_FOUND");
		assertThat(statusOf(ana, id)).isEqualTo("IN_REVIEW");
	}

	@RepeatedTest(5)
	void takenBackAndApprovedAtOnceOnlyOneHappens() throws Exception {
		long id = inReview(ana, venue);
		CyclicBarrier together = new CyclicBarrier(2);
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			Future<Integer> back = pool.submit(() -> {
				together.await();
				return withdraw(ana, id).getResponse().getStatus();
			});
			Future<Integer> approval = pool.submit(() -> {
				together.await();
				return post(boss, "/api/admin/events/{id}/approve", null, id).getResponse().getStatus();
			});

			assertThat(List.of(back.get(), approval.get())).containsExactlyInAnyOrder(200, 409);
			assertThat(statusOf(ana, id)).isEqualTo(back.get() == 200 ? "DRAFT" : "APPROVED");
		}
	}

	// ---------------------------------------------------------------- case 117

	@Test
	void draftsAndRejectedEventsAreDeleted() {
		for (long id : new long[] { draft(ana, venue), rejected(ana, boss, venue) }) {
			assertThat(remove(ana, id)).hasStatus(204);
			assertRefused(get(ana, "/api/organizer/events/{id}", id), 404, "EVENT_NOT_FOUND");
		}
		assertThat(ids(get(ana, "/api/organizer/events"))).isEmpty();
	}

	@Test
	void eventsInReviewOrApprovedAreNotDeleted() {
		for (long id : new long[] { inReview(ana, venue), approved(ana, boss, validBody(venue)) }) {
			assertRefused(remove(ana, id), 409, "INVALID_STATE");
			assertThat(get(ana, "/api/organizer/events/{id}", id)).hasStatusOk();
		}
	}

	@Test
	void theEventOfAnotherOrganizerIsNotDeleted() {
		long id = draft(ana, venue);

		assertRefused(remove(organizer(), id), 404, "EVENT_NOT_FOUND");
		assertRefused(remove(ana, 987654), 404, "EVENT_NOT_FOUND");
		assertThat(get(ana, "/api/organizer/events/{id}", id)).hasStatusOk();
	}

}
