package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 159 and 160: sales by zone and function, and the cover. */
class SalesByZoneTests extends ManagementApiTest {

	private Person ana;

	private Venue venue;

	private EventBody body;

	@BeforeEach
	void arrange() {
		ana = organizer();
		venue = newVenue();
		body = validBody(venue);
	}

	@Test
	void everyZoneOfEveryFunctionHasItsSales() {
		long id = approved(ana, admin(), body.withOtherDates(body.startsAt().plus(1, ChronoUnit.DAYS)));
		List<Number> functions = list(get(ana, "/api/organizer/events/{id}", id), "$.functions[*].id");
		UUID order = fixtures.order(buyer().id(), functions.get(1).longValue(), venue.general(), 3, "PAID");
		jdbc.update("UPDATE orders SET amount = 60 WHERE id = ?", order);
		fixtures.order(buyer().id(), id, venue.general(), 2, "FAILED");

		MvcTestResult sales = get(ana, "/api/organizer/events/{id}/sales", id);

		assertThat((List<?>) list(sales, "$")).hasSize(4);
		String sold = "$[?(@.functionId == " + functions.get(1) + " && @.zoneId == " + venue.general() + ")]";
		assertThat(ManagementApiTest.<Integer>list(sales, sold + ".sold")).containsExactly(3);
		assertThat(ManagementApiTest.<Integer>list(sales, sold + ".capacity")).containsExactly(300);
		assertThat(ManagementApiTest.<String>list(sales, sold + ".revenue")).containsExactly("60.00");
		assertThat(ManagementApiTest.<Integer>list(sales, "$[*].sold")).containsExactlyInAnyOrder(0, 0, 0, 3);
	}

	@Test
	void theyAreOnlyForTheirOrganizer() {
		long id = approved(ana, admin(), body);

		assertThat(get(organizer(), "/api/organizer/events/{id}/sales", id)).hasStatus(404);
	}

	@Test
	void theCoverChosenReachesTheCatalogue() {
		String json = body.json().replaceFirst("\\{", "{\"cover\": \"music-2\", ");
		MvcTestResult created = post(ana, "/api/organizer/events", json);
		assertThat(created).hasStatus(201);
		assertThat(text(created, "$.cover")).isEqualTo("music-2");
		long id = longOf(created, "$.id");
		post(ana, "/api/organizer/events/{id}/submit", null, id);
		post(admin(), "/api/admin/events/{id}/approve", null, id);

		assertThat(text(get(ANONYMOUS, "/api/events/{id}", id), "$.cover")).isEqualTo("music-2");
		assertThat(ManagementApiTest.<String>list(get(ANONYMOUS, "/api/events"), "$[?(@.id == " + id + ")].cover")).containsExactly("music-2");
	}

	@Test
	void aCoverThatIsNotInTheGalleryIsRefused() {
		String json = body.json().replaceFirst("\\{", "{\"cover\": \"http://evil\", ");

		assertThat(post(ana, "/api/organizer/events", json)).hasStatus(400);
	}

}
