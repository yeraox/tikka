package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, case 48: what an organizer sees of their sales. */
class SalesSummaryTests extends ManagementApiTest {

	private Person ana;

	private Venue venue;

	private long event;

	@BeforeEach
	void arrange() {
		ana = organizer();
		venue = newVenue();
		fixtures.seats(venue.seated(), "A", 10);
		// 10 seats and 300 places
		event = approved(ana, admin(), validBody(venue));
	}

	/** Each order is of another buyer: an account buys once per event. */
	private void order(long zone, int quantity, String amount, String status) {
		UUID id = fixtures.order(buyer().id(), event, zone, quantity, status);
		jdbc.update("UPDATE orders SET amount = ?::numeric WHERE id = ?", amount, id);
	}

	@Test
	void anEventWithoutSalesShowsItsCapacityAndZeros() {
		MvcTestResult result = get(ana, "/api/organizer/events/{id}", event);

		assertThat(longOf(result, "$.sales.sold")).isZero();
		assertThat(longOf(result, "$.sales.capacity")).isEqualTo(310);
		assertThat(text(result, "$.sales.revenue")).isEqualTo("0.00");
	}

	@Test
	void onlyPaidOrdersCount() {
		order(venue.seated(), 2, "70.00", "PAID");
		order(venue.general(), 3, "60.50", "PAID");
		order(venue.general(), 4, "80.00", "PENDING");
		order(venue.general(), 1, "20.00", "FAILED");
		order(venue.general(), 1, "20.00", "EXPIRED");
		order(venue.general(), 1, "20.00", "REFUNDED");

		MvcTestResult one = get(ana, "/api/organizer/events/{id}", event);
		MvcTestResult list = get(ana, "/api/organizer/events");

		assertThat(longOf(one, "$.sales.sold")).isEqualTo(5);
		assertThat(text(one, "$.sales.revenue")).isEqualTo("130.50");
		assertThat(longOf(list, "$[0].sales.sold")).isEqualTo(5);
		assertThat(text(list, "$[0].sales.revenue")).isEqualTo("130.50");
	}

	@Test
	void theSalesOfAnotherEventAreNotMixedIn() {
		order(venue.general(), 3, "60.00", "PAID");
		long other = draft(ana, newVenue());

		assertThat(longOf(get(ana, "/api/organizer/events/{id}", other), "$.sales.sold")).isZero();
		assertThat(ids(get(organizer(), "/api/organizer/events"))).isEmpty();
	}

}
