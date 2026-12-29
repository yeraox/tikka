package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 146 to 150: what the administrator sees of the whole site. */
class AdminPanelTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	// Case 146
	@Test
	void anEventInReviewCanBeSeenAsBuyersWillSeeIt() {
		EventBody body = validBody(venue).withCategory("MUSIC");
		long id = inReview(ana, body);
		assertThat(get(ANONYMOUS, "/api/events/{id}", id)).hasStatus(404);

		MvcTestResult preview = get(boss, "/api/admin/events/{id}/preview", id);

		assertThat(text(preview, "$.name")).isEqualTo(body.name());
		assertThat(text(preview, "$.venue.type")).isEqualTo("THEATRE");
		assertThat((List<?>) list(preview, "$.zones")).hasSize(2);
		post(boss, "/api/admin/events/{id}/approve", null, id);
		assertThat(body(preview)).isEqualTo(body(get(ANONYMOUS, "/api/events/{id}", id)));
	}

	// Case 147
	@Test
	void thePanelCountsWhatIsWaitingAndWhatWasSoldToday() {
		long review = inReview(ana, venue);
		long stuck = inReview(ana, newVenue());
		jdbc.update("UPDATE event SET sale_opens_at = now() - interval '1 minute' WHERE id = ?", stuck);
		long sale = approved(ana, boss, validBody(newVenue()));
		saleOpenedAt(sale, Instant.now().minus(1, ChronoUnit.MINUTES));
		UUID order = fixtures.order(buyer().id(), sale, venue.general(), 3, "PAID");
		jdbc.update("UPDATE orders SET amount = 60 WHERE id = ?", order);
		UUID old = fixtures.order(buyer().id(), sale, venue.general(), 5, "PAID");
		jdbc.update("UPDATE orders SET created_at = now() - interval '3 days', updated_at = now() - interval '3 days' WHERE id = ?", old);
		EventBody next = validBody(newVenue());
		long following = approved(ana, boss, next);

		MvcTestResult panel = get(boss, "/api/admin/summary");

		assertThat(longOf(panel, "$.inReview")).isEqualTo(2);
		assertThat(longOf(panel, "$.outOfTime")).isEqualTo(1);
		assertThat(longOf(panel, "$.changes")).isZero();
		assertThat(longOf(panel, "$.saleNow.id")).isEqualTo(sale);
		assertThat(longOf(panel, "$.saleNow.sold")).isEqualTo(8);
		assertThat(longOf(panel, "$.nextSale.id")).isEqualTo(following);
		assertThat(longOf(panel, "$.soldToday")).isEqualTo(3);
		assertThat(text(panel, "$.revenueToday")).isEqualTo("60.00");
		assertThat(review).isPositive();
	}

	@Test
	void withNothingOnSaleItSaysSo() {
		MvcTestResult panel = get(boss, "/api/admin/summary");

		assertThat(list(panel, "$..saleNow")).containsOnlyNulls();
		assertThat(longOf(panel, "$.soldToday")).isZero();
	}

	// Case 148
	@Test
	void theOrganizersComeWithTheirEventsAndWhenTheyWereLastSeen() {
		draft(ana, validBody(venue));
		inReview(ana, newVenue());
		buyer();

		MvcTestResult organizers = get(boss, "/api/admin/organizers");

		List<String> emails = list(organizers, "$[*].email");
		assertThat(emails).contains(ana.email()).doesNotContain(boss.email()).noneMatch(e -> e.startsWith("buyer"));
		String who = "$[?(@.email == '" + ana.email() + "')]";
		assertThat(ManagementApiTest.<Integer>list(organizers, who + ".events.DRAFT")).containsExactly(1);
		assertThat(ManagementApiTest.<Integer>list(organizers, who + ".events.IN_REVIEW")).containsExactly(1);
		assertThat(Instant.parse((String) list(organizers, who + ".lastSeenAt").getFirst()))
				.isAfter(Instant.now().minus(5, ChronoUnit.MINUTES));
	}

	// Case 149
	@Test
	void theSystemTabSaysThatEverythingAnswersAndNoRuleIsBroken() {
		MvcTestResult system = get(boss, "/api/admin/system");

		assertThat(ManagementApiTest.<Boolean>list(system, "$.services[*].up")).containsExactly(true, true);
		assertThat(ManagementApiTest.<String>list(system, "$.services[*].name")).containsExactly("PostgreSQL", "Redis");
		assertThat(ManagementApiTest.<Integer>list(system, "$.invariants[*].broken")).isNotEmpty().containsOnly(0);
		assertThat(longOf(system, "$.payments.unanswered")).isZero();
	}

	@Test
	void theSystemTabCountsStuckPaymentsRefundsAndBrokenRules() {
		long sale = approved(ana, boss, validBody(venue));
		UUID stuck = fixtures.order(buyer().id(), sale, venue.general(), 1, "PENDING");
		jdbc.update("UPDATE orders SET created_at = now() - interval '10 minutes' WHERE id = ?", stuck);
		fixtures.order(buyer().id(), sale, venue.general(), 1, "REFUNDED");
		fixtures.order(buyer().id(), sale, venue.general(), 2, "PAID"); // without its two tickets

		MvcTestResult system = get(boss, "/api/admin/system");

		assertThat(longOf(system, "$.payments.unanswered")).isEqualTo(1);
		assertThat(longOf(system, "$.payments.refundedToday")).isEqualTo(1);
		assertThat(ManagementApiTest.<Integer>list(system, "$.invariants[?(@.rule == 'TICKETS_MATCH_ORDER')].broken")).containsExactly(1);
	}

	// Case 150
	@ParameterizedTest
	@ValueSource(strings = { "/api/admin/summary", "/api/admin/organizers", "/api/admin/system", "/api/admin/changes", "/api/admin/events/1/preview" })
	void onlyTheAdministratorSeesIt(String uri) {
		assertThat(get(ana, uri)).hasStatus(403);
		assertThat(get(buyer(), uri)).hasStatus(403);
		assertThat(get(ANONYMOUS, uri)).hasStatus(401);
	}

}
