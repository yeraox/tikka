package com.tikka.storefront;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.Test;

/** Phase 11, case 151: events whose sale is over. */
class ClosedSalesTests extends ManagementApiTest {

	private final Instant now = Instant.now();

	private long event(String name, long daysToStart, long minutesSinceClosing) {
		long venue = fixtures.venue(name);
		long zone = fixtures.zone(venue, "Pista", "GENERAL");
		Instant closed = now.minus(minutesSinceClosing, ChronoUnit.MINUTES);
		long id = fixtures.event(venue, name, "APPROVED", now.plus(daysToStart, ChronoUnit.DAYS), closed.minus(1, ChronoUnit.HOURS), closed);
		fixtures.eventZone(id, zone, "20.00", 100);
		return id;
	}

	private List<Long> catalog() {
		return ids(get(ANONYMOUS, "/api/events"));
	}

	@Test
	void theyGoLastAlthoughTheyStartSooner() {
		long closed = event("Closed", 5, 60);
		long open = event("Open", 20, -30);

		assertThat(catalog()).containsExactly(open, closed);
	}

	@Test
	void aDayAfterClosingTheyLeaveTheCatalogueButKeepTheirPage() {
		long gone = event("Gone", 5, 24 * 60 + 1);
		long still = event("Still", 6, 23 * 60);

		assertThat(catalog()).containsExactly(still);
		assertThat(get(ANONYMOUS, "/api/events/{id}", gone)).hasStatusOk();
	}

	@Test
	void aSaleThatOpensAgainBringsItBack() {
		long gone = event("Gone", 5, 24 * 60 + 1);

		fixtures.saleWindow(gone, now.plus(1, ChronoUnit.DAYS), now.plus(25, ChronoUnit.HOURS));

		assertThat(catalog()).containsExactly(gone);
	}

}
