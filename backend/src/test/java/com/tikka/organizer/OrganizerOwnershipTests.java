package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 13 to 16: an organizer only touches their own events (and nobody else touches them at all). */
class OrganizerOwnershipTests extends ManagementApiTest {

	private Person owner;

	private Person intruder;

	private Venue venue;

	private long event;

	@BeforeEach
	void arrange() {
		owner = organizer();
		intruder = organizer();
		venue = newVenue();
		event = draft(owner, venue);
	}

	private void assertNotFound(MvcTestResult result) {
		assertThat(result).hasStatus(404);
		assertThat(code(result)).isEqualTo("EVENT_NOT_FOUND");
	}

	@Test
	void anotherOrganizersEventLooksJustLikeOneThatDoesNotExist() {
		MvcTestResult theirs = get(intruder, "/api/organizer/events/{id}", event);
		MvcTestResult missing = get(intruder, "/api/organizer/events/{id}", event + 1000);

		assertNotFound(theirs);
		assertNotFound(missing);
		assertThat(body(theirs).replaceAll("/api/organizer/events/\\d+", "")).isEqualTo(body(missing).replaceAll("/api/organizer/events/\\d+", ""));
	}

	@Test
	void editingAnotherOrganizersEventIsNotFoundAndChangesNothing() {
		var before = get(owner, "/api/organizer/events/{id}", event);

		MvcTestResult attempt = put(intruder, "/api/organizer/events/{id}", validBody(venue).withName("Hijacked").json(), event);

		assertNotFound(attempt);
		assertThat(body(get(owner, "/api/organizer/events/{id}", event))).isEqualTo(body(before));
	}

	@Test
	void submittingAnotherOrganizersEventIsNotFoundAndItStaysADraft() {
		assertNotFound(post(intruder, "/api/organizer/events/{id}/submit", null, event));

		assertThat(statusOf(owner, event)).isEqualTo("DRAFT");
	}

	@Test
	void anotherOrganizersListHasNothingOfMine() {
		assertThat(ids(get(intruder, "/api/organizer/events"))).isEmpty();
	}

	@Test
	void anAdministratorCannotEditOrSubmitAnyonesEvents() {
		Person boss = admin();

		assertThat(put(boss, "/api/organizer/events/{id}", validBody(venue).json(), event)).hasStatus(403);
		assertThat(post(boss, "/api/organizer/events/{id}/submit", null, event)).hasStatus(403);
		assertThat(get(boss, "/api/organizer/events/{id}", event)).hasStatus(403);
		assertThat(statusOf(owner, event)).isEqualTo("DRAFT");
	}

}
