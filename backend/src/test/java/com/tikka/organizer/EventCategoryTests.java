package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Phase 10, cases 2 to 5: the organizer chooses the category of an event. */
class EventCategoryTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
	}

	// ---------------------------------------------------------------- case 2

	@Test
	void theCategoryChosenWhenCreatingReachesTheCatalog() {
		long id = approved(ana, boss, validBody(venue).withCategory("MUSIC"));

		assertThat(text(get(ANONYMOUS, "/api/events/{id}", id), "$.category")).isEqualTo("MUSIC");
	}

	// ---------------------------------------------------------------- case 3

	@Test
	void theOrganizerChangesTheCategoryOfADraft() {
		long id = draft(ana, validBody(venue).withCategory("MUSIC"));

		assertThat(put(ana, "/api/organizer/events/{id}", validBody(venue).withCategory("DANCE").json(), id)).hasStatusOk();

		assertThat(text(get(ana, "/api/organizer/events/{id}", id), "$.category")).isEqualTo("DANCE");
	}

	// ---------------------------------------------------------------- case 4

	@Test
	void anUnknownCategoryIsRejected() {
		var result = post(ana, "/api/organizer/events", validBody(venue).withCategory("CIRCUS").json());

		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo("INVALID_CATEGORY");
	}

	// ---------------------------------------------------------------- case 5

	@Test
	void withTheSaleOpenTheCategoryIsLocked() {
		EventBody body = validBody(venue).withCategory("MUSIC");
		long id = approved(ana, boss, body);
		Instant opened = Instant.now().minus(1, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
		saleOpenedAt(id, opened);

		var result = put(ana, "/api/organizer/events/{id}", body.withSaleOpensAt(opened).withCategory("DANCE").json(), id);

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("EVENT_NOT_EDITABLE");
		assertThat(text(get(ANONYMOUS, "/api/events/{id}", id), "$.category")).isEqualTo("MUSIC");
	}

}
