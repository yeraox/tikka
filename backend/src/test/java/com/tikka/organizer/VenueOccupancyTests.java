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

/** Phase 11, cases 121 to 124: an event lasts some time, and its venue is taken from two hours before to two hours after. */
class VenueOccupancyTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	/** It lasts an hour and a half. */
	private EventBody first;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
		first = validBody(venue).withDuration(90);
	}

	private EventBody startingAfterTheFirst(long minutes, int duration) {
		return validBody(venue).withStartsAt(first.startsAt().plus(minutes, ChronoUnit.MINUTES)).withDuration(duration);
	}

	private MvcTestResult submit(long id) {
		return post(ana, "/api/organizer/events/{id}/submit", null, id);
	}

	private void assertVenueBusy(MvcTestResult result) {
		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("VENUE_BUSY");
	}

	// Case 121
	@ParameterizedTest
	@ValueSource(ints = { 15, 1440 })
	void theDurationIsKept(int minutes) {
		long id = draft(ana, first.withDuration(minutes));

		assertThat(longOf(get(ana, "/api/organizer/events/{id}", id), "$.durationMinutes")).isEqualTo(minutes);
	}

	@Test
	void withoutADurationAnEventLastsTwoHours() {
		long id = draft(ana, first.withDuration(null));

		assertThat(longOf(get(ana, "/api/organizer/events/{id}", id), "$.durationMinutes")).isEqualTo(120);
	}

	@ParameterizedTest
	@ValueSource(ints = { -1, 0, 14, 1441 })
	void otherDurationsAreRejected(int minutes) {
		assertThat(post(ana, "/api/organizer/events", first.withDuration(minutes).json())).hasStatus(400);
	}

	// Case 122: it ends 90 minutes after its start, and the next one can start 120 minutes later
	@ParameterizedTest(name = "{0} minutes after")
	@ValueSource(longs = { 0, 209, -179 })
	void theVenueOfAnApprovedEventIsTaken(long minutes) {
		approved(ana, boss, first);

		assertVenueBusy(submit(draft(ana, startingAfterTheFirst(minutes, 60))));
	}

	@ParameterizedTest(name = "{0} minutes after")
	@ValueSource(longs = { 210, -180 })
	void twoHoursBetweenEventsAreEnough(long minutes) {
		approved(ana, boss, first);

		assertThat(submit(draft(ana, startingAfterTheFirst(minutes, 60)))).hasStatusOk();
	}

	@Test
	void anEventInReviewTakesTheVenueToo() {
		inReview(ana, first);

		assertVenueBusy(submit(draft(ana, startingAfterTheFirst(0, 60))));
	}

	// Case 123
	@Test
	void anotherVenueAtTheSameHourIsFree() {
		approved(ana, boss, first);

		assertThat(submit(draft(ana, validBody(newVenue()).withStartsAt(first.startsAt())))).hasStatusOk();
	}

	@Test
	void draftsAndRejectedEventsDoNotTakeTheVenue() {
		draft(ana, first);
		long rejected = inReview(ana, startingAfterTheFirst(0, 60));
		assertThat(post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"No\"}", rejected)).hasStatusOk();

		assertThat(submit(draft(ana, startingAfterTheFirst(0, 60)))).hasStatusOk();
	}

	// Case 124
	@Test
	void anApprovalChecksTheVenueAgain() {
		approved(ana, boss, first);
		long late = inReviewWithTakenHours(ana, startingAfterTheFirst(0, 60));

		assertVenueBusy(post(boss, "/api/admin/events/{id}/approve", null, late));
	}

	@RepeatedTest(5)
	void ofTwoApprovalsAtOnceForTheSameVenueExactlyOneGetsIn() throws Exception {
		List<Long> events = List.of(inReviewWithTakenHours(ana, first), inReviewWithTakenHours(ana, startingAfterTheFirst(30, 60)));
		CyclicBarrier together = new CyclicBarrier(2);
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Future<Integer>> answers = events.stream().map(id -> pool.submit(() -> {
				together.await();
				return post(boss, "/api/admin/events/{id}/approve", null, id).getResponse().getStatus();
			})).toList();

			assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(200, 409);
		}
	}

}
