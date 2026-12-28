package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 1 to 5: who may call what. */
class AccessByRoleTests extends ManagementApiTest {

	private record Endpoint(String method, String uri, String json) {

		@Override
		public String toString() {
			return method + " " + uri;
		}

	}

	private static final List<Endpoint> ORGANIZER = List.of(
			new Endpoint("GET", "/api/organizer/venues", null),
			new Endpoint("POST", "/api/organizer/events", "{}"),
			new Endpoint("GET", "/api/organizer/events", null),
			new Endpoint("GET", "/api/organizer/events/1", null),
			new Endpoint("PUT", "/api/organizer/events/1", "{}"),
			new Endpoint("POST", "/api/organizer/events/1/submit", null),
			new Endpoint("POST", "/api/organizer/events/1/reopen", "{}"));

	private static final List<Endpoint> ADMIN = List.of(
			new Endpoint("GET", "/api/admin/events", null),
			new Endpoint("GET", "/api/admin/events/1", null),
			new Endpoint("POST", "/api/admin/events/1/approve", null),
			new Endpoint("POST", "/api/admin/events/1/reject", "{\"reason\": \"No\"}"),
			new Endpoint("POST", "/api/admin/organizers", "{\"email\": \"a@mail.com\"}"));

	private Venue venue;

	@BeforeEach
	void arrange() {
		venue = newVenue();
	}

	private MvcTestResult call(Person who, Endpoint endpoint) {
		return switch (endpoint.method()) {
			case "GET" -> get(who, endpoint.uri());
			case "PUT" -> put(who, endpoint.uri(), endpoint.json());
			default -> post(who, endpoint.uri(), endpoint.json());
		};
	}

	private void assertAll(Person who, List<Endpoint> endpoints, int status) {
		for (Endpoint endpoint : endpoints) {
			assertThat(call(who, endpoint).getResponse().getStatus()).as("%s as %s", endpoint, who.email()).isEqualTo(status);
		}
	}

	@Test
	void withoutASessionEverythingIsUnauthorized() {
		assertAll(ANONYMOUS, ORGANIZER, 401);
		assertAll(ANONYMOUS, ADMIN, 401);
	}

	@Test
	void aBuyerIsForbiddenEverywhere() {
		Person ana = buyer();

		assertAll(ana, ORGANIZER, 403);
		assertAll(ana, ADMIN, 403);
	}

	@Test
	void anAdministratorIsForbiddenFromTheOrganizerEndpoints() {
		assertAll(admin(), ORGANIZER, 403);
	}

	@Test
	void anOrganizerIsForbiddenFromTheAdministratorEndpoints() {
		assertAll(organizer(), ADMIN, 403);
	}

	@Test
	void forbiddenAnswersCarryAnAccessDeniedCode() {
		assertThat(code(get(buyer(), "/api/admin/events"))).isEqualTo("ACCESS_DENIED");
	}

	@Test
	void aWriteWithoutTheCsrfTokenIsForbiddenAndDoesNothing() {
		Person ana = organizer();
		Person boss = admin();
		long review = inReview(ana, venue);

		assertThat(mvc.perform(mvc.post().uri("/api/organizer/events").cookie(ana.session())
				.contentType(MediaType.APPLICATION_JSON).content(validBody(venue).json()))).hasStatus(403);
		assertThat(mvc.perform(mvc.post().uri("/api/admin/events/{id}/approve", review).cookie(boss.session())))
				.hasStatus(403);
		assertThat(mvc.perform(mvc.put().uri("/api/organizer/events/{id}", review).cookie(ana.session())
				.contentType(MediaType.APPLICATION_JSON).content(validBody(venue).json()))).hasStatus(403);

		assertThat(ids(get(ana, "/api/organizer/events"))).containsExactly(review);
		assertThat(statusOf(ana, review)).isEqualTo("IN_REVIEW");
	}

}
