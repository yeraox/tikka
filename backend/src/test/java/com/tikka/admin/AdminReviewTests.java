package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 28 to 34, 36 to 38: reviewing, approving and rejecting. */
class AdminReviewTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	private MvcTestResult approve(long id) {
		return post(boss, "/api/admin/events/{id}/approve", null, id);
	}

	private MvcTestResult reject(long id, String json) {
		return post(boss, "/api/admin/events/{id}/reject", json, id);
	}

	private Instant inDays(int days, int plusMinutes) {
		return Instant.now().plus(days, ChronoUnit.DAYS).plus(plusMinutes, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
	}

	private static Instant minutesAfter(Instant moment, long minutes) {
		return moment.plus(minutes, ChronoUnit.MINUTES);
	}

	/** An event that sells between those two moments. */
	private EventBody selling(Instant opens, Instant closes) {
		return validBody(newVenue()).withStartsAt(opens.plus(20, ChronoUnit.DAYS)).withSale(opens, closes);
	}

	private void assertTooCloseTo(long conflicting, long id) {
		MvcTestResult result = approve(id);

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_OPENING_TOO_CLOSE");
		assertThat(longOf(result, "$.conflictingEventId")).isEqualTo(conflicting);
		assertThat(statusOf(ana, id)).isEqualTo("IN_REVIEW");
		assertThat(isInPublicCatalog(id)).isFalse();
	}

	/** A sale of two hours. */
	private EventBody opening(Instant moment) {
		return validBody(newVenue()).withSaleOpensAt(moment).withStartsAt(moment.plus(20, ChronoUnit.DAYS));
	}

	// ---------------------------------------------------------------- case 28

	@Test
	void theListHasOnlyEventsInReviewByDefaultWithTheOrganizersEmail() {
		long review = inReview(ana, venue);
		draft(ana, venue);
		rejected(ana, boss, venue);
		approved(ana, boss, validBody(venue));

		MvcTestResult list = get(boss, "/api/admin/events");

		assertThat(list).hasStatusOk();
		assertThat(ids(list)).containsExactly(review);
		assertThat(text(list, "$[0].organizerEmail")).isEqualTo(ana.email());
		assertThat(text(list, "$[0].status")).isEqualTo("IN_REVIEW");
		assertThat(text(list, "$[0].venueName")).startsWith("Venue ");
	}

	@Test
	void theListCanBeFilteredByAnotherStatus() {
		inReview(ana, venue);
		long drafted = draft(ana, venue);
		long rejected = rejected(ana, boss, venue);
		long approved = approved(ana, boss, validBody(venue));

		assertThat(ids(get(boss, "/api/admin/events?status=DRAFT"))).containsExactly(drafted);
		assertThat(ids(get(boss, "/api/admin/events?status=REJECTED"))).containsExactly(rejected);
		assertThat(ids(get(boss, "/api/admin/events?status=APPROVED"))).containsExactly(approved);
	}

	@Test
	void theListIsOrderedBySaleOpeningThenId() {
		long late = inReview(ana, opening(inDays(50, 0)));
		long early = inReview(ana, opening(inDays(40, 0)));

		assertThat(ids(get(boss, "/api/admin/events"))).containsExactly(early, late);
	}

	@Test
	void anInvalidStatusFilterIsAValidationError() {
		MvcTestResult result = get(boss, "/api/admin/events?status=NOPE");

		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo("VALIDATION_ERROR");
	}

	// ---------------------------------------------------------------- case 29

	@Test
	void theDetailOfAnyStatusIsAvailableWithTheOrganizersEmail() {
		long drafted = draft(ana, venue);
		long review = inReview(ana, venue);

		for (long id : new long[] { drafted, review }) {
			MvcTestResult detail = get(boss, "/api/admin/events/{id}", id);
			assertThat(detail).hasStatusOk();
			assertThat(longOf(detail, "$.id")).isEqualTo(id);
			assertThat(text(detail, "$.organizerEmail")).isEqualTo(ana.email());
			assertThat(this.<Object>list(detail, "$.zones")).hasSize(2);
		}
	}

	@Test
	void theDetailOfAnEventThatDoesNotExistIsNotFound() {
		MvcTestResult result = get(boss, "/api/admin/events/{id}", 987654);

		assertThat(result).hasStatus(404);
		assertThat(code(result)).isEqualTo("EVENT_NOT_FOUND");
	}

	// ---------------------------------------------------------------- cases 30 and 31

	@Test
	void approvingAnEventInReviewMakesItPublic() {
		long id = inReview(ana, venue);
		assertThat(isInPublicCatalog(id)).isFalse();

		MvcTestResult result = approve(id);

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.status")).isEqualTo("APPROVED");
		assertThat(statusOf(ana, id)).isEqualTo("APPROVED");
		assertThat(isInPublicCatalog(id)).isTrue();
		assertThat(ids(mvc.perform(mvc.get().uri("/api/events")))).contains(id);
	}

	@Test
	void approvingFromAnyOtherStatusIsAnInvalidState() {
		long drafted = draft(ana, venue);
		long rejected = rejected(ana, boss, venue);
		long approved = approved(ana, boss, validBody(venue));

		for (long id : new long[] { drafted, rejected, approved }) {
			MvcTestResult result = approve(id);
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("INVALID_STATE");
		}
		assertThat(statusOf(ana, drafted)).isEqualTo("DRAFT");
		assertThat(statusOf(ana, rejected)).isEqualTo("REJECTED");
	}

	// Phase 11, case 44
	@Test
	void anEventWhoseSaleShouldHaveOpenedAlreadyCannotBeApprovedButCanBeRejected() {
		long id = inReview(ana, venue);
		saleOpenedAt(id, Instant.now().minus(1, ChronoUnit.MINUTES));

		MvcTestResult result = approve(id);

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_DATE_IN_PAST");
		assertThat(statusOf(ana, id)).isEqualTo("IN_REVIEW");
		assertThat(post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"Too late\"}", id)).hasStatusOk();
	}

	// Phase 11, case 40
	@Test
	void theAdministratorSeesWhenTheSaleCloses() {
		var body = validBody(venue);
		long id = inReview(ana, body);

		assertThat(text(get(boss, "/api/admin/events/{id}", id), "$.saleClosesAt")).isEqualTo(body.saleClosesAt().toString());
		assertThat(this.<String>list(get(boss, "/api/admin/events"), "$[?(@.id == " + id + ")].saleClosesAt"))
				.containsExactly(body.saleClosesAt().toString());
	}

	// ---------------------------------------------------------------- cases 32 to 34; phase 11, case 67

	// Case 67
	@Test
	void aSaleOpeningLessThanThirtyMinutesAfterAnApprovedOneClosesIsRefusedAndStaysInReview() {
		Instant first = inDays(40, 0);
		approved(ana, boss, opening(inDays(35, 0)));
		long approved = approved(ana, boss, opening(first));

		assertTooCloseTo(approved, inReviewWithTakenHours(ana, opening(minutesAfter(first, 120 + 29))));
	}

	// Case 67
	@Test
	void aSaleClosingLessThanThirtyMinutesBeforeAnApprovedOneOpensIsRefusedToo() {
		Instant first = inDays(40, 0);
		approved(ana, boss, opening(inDays(45, 0)));
		long approved = approved(ana, boss, opening(first));

		assertTooCloseTo(approved, inReviewWithTakenHours(ana, opening(minutesAfter(first, -120 - 29))));
	}

	// Case 67
	/** The approved sale takes the minutes 0 to 90 and the other one, those of the row. */
	@ParameterizedTest(name = "{2}")
	@CsvSource({ "80, 200, it opens before the approved one closes", "-110, 10, it closes after the approved one opens",
			"30, 60, inside the approved one", "-10, 100, around the approved one",
			"90, 210, right after the approved one", "-120, 0, right before the approved one" })
	void aSaleThatOverlapsAnApprovedOneOrTouchesItIsRefused(long opens, long closes, String description) {
		Instant first = inDays(40, 0);
		long approved = approved(ana, boss, selling(first, minutesAfter(first, 90)));

		assertTooCloseTo(approved, inReviewWithTakenHours(ana, selling(minutesAfter(first, opens), minutesAfter(first, closes))));
	}

	// Case 67
	@Test
	void anApprovedSaleThatIsAlreadyOverCountsTheSameWay() {
		Instant opens = inDays(0, 15);
		long over = approved(ana, boss, validBody(venue));
		long next = inReview(ana, opening(opens));
		fixtures.saleWindow(over, minutesAfter(opens, -29 - 60), minutesAfter(opens, -29));

		assertTooCloseTo(over, next);

		fixtures.saleWindow(over, minutesAfter(opens, -30 - 60), minutesAfter(opens, -30));
		assertThat(approve(next)).hasStatusOk();
	}

	@Test
	void theSameMomentIsTooClose() {
		Instant first = inDays(40, 0);
		long approved = approved(ana, boss, opening(first));

		assertTooCloseTo(approved, inReviewWithTakenHours(ana, opening(first)));
	}

	@Test
	void theRuleCountsEventsOfAnyVenueAndAnyOrganizer() {
		Instant first = inDays(40, 0);
		Person other = organizer();
		long approved = approved(other, boss,
				validBody(newVenue()).withSaleOpensAt(first).withStartsAt(first.plus(20, ChronoUnit.DAYS)));

		assertTooCloseTo(approved, inReviewWithTakenHours(ana, opening(minutesAfter(first, 120 + 29))));
	}

	// Case 67
	@Test
	void withExactlyThirtyMinutesBetweenSalesItIsApprovedBeforeAndAfter() {
		Instant first = inDays(40, 0);
		approved(ana, boss, selling(first, minutesAfter(first, 20)));
		long after = inReview(ana, opening(minutesAfter(first, 20 + 30)));
		long before = inReview(ana, opening(minutesAfter(first, -30 - 120)));

		assertThat(approve(after)).hasStatusOk();
		assertThat(approve(before)).hasStatusOk();
	}

	@Test
	void onlyApprovedEventsCountForTheRule() {
		Instant first = inDays(40, 0);
		inReview(ana, opening(first));
		draft(ana, opening(first.plus(10, ChronoUnit.MINUTES)));
		rejected(ana, boss, venue);
		long target = inReviewWithTakenHours(ana, opening(first.plus(20, ChronoUnit.MINUTES)));

		assertThat(approve(target)).hasStatusOk();
	}

	// ---------------------------------------------------------------- case 36

	@Test
	void rejectingWithAReasonShowsItToTheOrganizer() {
		long id = inReview(ana, venue);

		MvcTestResult result = reject(id, "{\"reason\": \"The prices look wrong\"}");

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.status")).isEqualTo("REJECTED");
		MvcTestResult mine = get(ana, "/api/organizer/events/{id}", id);
		assertThat(text(mine, "$.status")).isEqualTo("REJECTED");
		assertThat(text(mine, "$.rejectionReason")).isEqualTo("The prices look wrong");
		assertThat(isInPublicCatalog(id)).isFalse();
	}

	// ---------------------------------------------------------------- case 37

	@Test
	void aMissingOrEmptyReasonOrOneOverFiveHundredCharactersIsAValidationError() {
		long id = inReview(ana, venue);

		for (String json : new String[] { "{}", "{\"reason\": \"\"}", "{\"reason\": \"   \"}", "{\"reason\": \"\\u200b\\u00a0\"}",
				"{\"reason\": \"" + "x".repeat(501) + "\"}" }) {
			MvcTestResult result = reject(id, json);
			assertThat(result).hasStatus(400);
			assertThat(code(result)).isEqualTo("VALIDATION_ERROR");
		}
		assertThat(statusOf(ana, id)).isEqualTo("IN_REVIEW");
	}

	@Test
	void aReasonOfExactlyFiveHundredCharactersIsAccepted() {
		long id = inReview(ana, venue);

		assertThat(reject(id, "{\"reason\": \"" + "x".repeat(500) + "\"}")).hasStatusOk();
	}

	@Test
	void rejectingFromAnyOtherStatusIsAnInvalidState() {
		long drafted = draft(ana, venue);
		long approved = approved(ana, boss, validBody(venue));
		long rejected = rejected(ana, boss, venue);

		for (long id : new long[] { drafted, approved, rejected }) {
			MvcTestResult result = reject(id, "{\"reason\": \"No\"}");
			assertThat(result).hasStatus(409);
			assertThat(code(result)).isEqualTo("INVALID_STATE");
		}
		assertThat(statusOf(ana, approved)).isEqualTo("APPROVED");
	}

	// ---------------------------------------------------------------- case 38

	@Test
	void approvingOrRejectingAnEventThatDoesNotExistIsNotFound() {
		MvcTestResult approval = approve(987654);
		MvcTestResult rejection = reject(987654, "{\"reason\": \"No\"}");

		assertThat(approval).hasStatus(404);
		assertThat(code(approval)).isEqualTo("EVENT_NOT_FOUND");
		assertThat(rejection).hasStatus(404);
		assertThat(code(rejection)).isEqualTo("EVENT_NOT_FOUND");
	}

}
