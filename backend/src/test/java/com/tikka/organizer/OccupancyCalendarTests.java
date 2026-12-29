package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, case 138: which hours are taken, without saying by whom. */
class OccupancyCalendarTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	private EventBody body;

	private long event;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
		body = validBody(venue).withDuration(90);
		event = approved(ana, boss, body);
	}

	private MvcTestResult calendar(long venueId, Instant from, String more) {
		return get(ana, "/api/organizer/calendar?venueId={v}&from={f}&to={t}" + more, venueId, from, from.plus(3, ChronoUnit.DAYS));
	}

	@Test
	void saysTheHoursOfTheSalesAndNothingElse() {
		MvcTestResult result = calendar(venue.id(), body.saleOpensAt().minus(1, ChronoUnit.DAYS), "");

		List<Object> sales = list(result, "$.sales");
		assertThat(sales).hasSize(1);
		assertThat(text(result, "$.sales[0].startsAt")).isEqualTo(body.saleOpensAt().toString());
		assertThat(text(result, "$.sales[0].endsAt")).isEqualTo(body.saleClosesAt().toString());
		assertThat(sales.getFirst().toString()).doesNotContain("name").doesNotContain("id");
	}

	@Test
	void saysWhenTheVenueIsTakenByEveryFunction() {
		MvcTestResult result = calendar(venue.id(), body.startsAt().minus(1, ChronoUnit.DAYS), "");

		assertThat(text(result, "$.venue[0].startsAt")).isEqualTo(body.startsAt().toString());
		assertThat(text(result, "$.venue[0].endsAt")).isEqualTo(body.startsAt().plus(90, ChronoUnit.MINUTES).toString());
		assertThat((List<?>) list(calendar(newVenue().id(), body.startsAt().minus(1, ChronoUnit.DAYS), ""), "$.venue")).isEmpty();
	}

	@Test
	void eventsInReviewCountAndDraftsDoNot() {
		EventBody other = validBody(venue).withSaleOpensAt(body.saleOpensAt().plus(3, ChronoUnit.HOURS));
		long id = draft(ana, other);
		assertThat((List<?>) list(calendar(venue.id(), body.saleOpensAt().minus(1, ChronoUnit.DAYS), ""), "$.sales")).hasSize(1);

		assertThat(post(ana, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();

		assertThat((List<?>) list(calendar(venue.id(), body.saleOpensAt().minus(1, ChronoUnit.DAYS), ""), "$.sales")).hasSize(2);
	}

	@Test
	void theEventBeingEditedDoesNotGetInItsOwnWay() {
		MvcTestResult result = calendar(venue.id(), body.saleOpensAt().minus(1, ChronoUnit.DAYS), "&except=" + event);

		assertThat((List<?>) list(result, "$.sales")).isEmpty();
	}

	@Test
	void aRangeTooLongOrBackwardsIsRefused() {
		Instant from = body.saleOpensAt();
		String uri = "/api/organizer/calendar?venueId={v}&from={f}&to={t}";

		assertThat(get(ana, uri, venue.id(), from, from.minus(1, ChronoUnit.DAYS))).hasStatus(400);
		assertThat(get(ana, uri, venue.id(), from, from.plus(63, ChronoUnit.DAYS))).hasStatus(400);
	}

}
