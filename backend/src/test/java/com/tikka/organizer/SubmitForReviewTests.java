package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 24 to 27: sending an event to review. */
class SubmitForReviewTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	private MvcTestResult submit(long id) {
		return post(ana, "/api/organizer/events/{id}/submit", null, id);
	}

	@Test
	void aDraftGoesToReview() {
		long id = draft(ana, venue);

		MvcTestResult result = submit(id);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.status")).isEqualTo("IN_REVIEW");
		assertThat(statusOf(ana, id)).isEqualTo("IN_REVIEW");
	}

	@Test
	void aRejectedEventGoesBackToReviewAndItsReasonIsCleared() {
		long id = rejected(ana, boss, venue);
		assertThat(text(get(ana, "/api/organizer/events/{id}", id), "$.rejectionReason")).isEqualTo("Needs work");

		MvcTestResult result = submit(id);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.status")).isEqualTo("IN_REVIEW");
		assertThat(body(get(ana, "/api/organizer/events/{id}", id))).contains("\"rejectionReason\":null");
	}

	@Test
	void anEventAlreadyInReviewOrApprovedCannotBeSubmittedAgain() {
		long review = inReview(ana, venue);
		long approved = approved(ana, boss, validBody(venue));

		for (long id : new long[] { review, approved }) {
			MvcTestResult result = submit(id);
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("INVALID_STATE");
		}
		assertThat(statusOf(ana, review)).isEqualTo("IN_REVIEW");
		assertThat(statusOf(ana, approved)).isEqualTo("APPROVED");
	}

	@Test
	void anEventWhoseSaleOpeningIsInThePastCannotBeSubmitted() {
		Instant past = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		long id = draft(ana, validBody(venue).withSaleOpensAt(past).withStartsAt(past.plus(10, ChronoUnit.DAYS)));

		MvcTestResult result = submit(id);

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_DATE_IN_PAST");
		assertThat(statusOf(ana, id)).isEqualTo("DRAFT");
	}

	@Test
	void submittingAnEventThatDoesNotExistIsNotFound() {
		assertThat(submit(987654)).hasStatus(404);
	}

}
