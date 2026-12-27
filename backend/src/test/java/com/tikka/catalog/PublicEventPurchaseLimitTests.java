package com.tikka.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.tikka.IntegrationTest;

/** Phase 11, case 6: the public event detail says how many tickets one person may buy. */
class PublicEventPurchaseLimitTests extends IntegrationTest {

	@Test
	void theEventDetailCarriesThePurchaseLimit() {
		long venue = fixtures.venue("Teatro Aurora");
		long event = fixtures.approvedEvent(venue, "Con limite", 10);
		fixtures.purchaseLimit(event, 3);

		assertThat(mvc.get().uri("/api/events/{id}", event))
				.hasStatusOk()
				.bodyJson().extractingPath("$.purchaseLimit").asNumber().isEqualTo(3);
	}

}
