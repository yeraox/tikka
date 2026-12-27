package com.tikka.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.tikka.IntegrationTest;

/** Phase 10, case 1: an event without a category is shown as OTHER. */
class EventCategoryCatalogTests extends IntegrationTest {

	@Test
	void anEventWithoutCategoryIsListedAndDetailedAsOther() {
		long venue = fixtures.venue("Teatro Aurora");
		long event = fixtures.approvedEvent(venue, "Sin categoria", 10);

		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[0].category").asString().isEqualTo("OTHER");
		assertThat(mvc.get().uri("/api/events/{id}", event))
				.hasStatusOk()
				.bodyJson().extractingPath("$.category").asString().isEqualTo("OTHER");
	}

}
