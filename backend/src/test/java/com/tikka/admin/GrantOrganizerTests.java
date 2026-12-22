package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 6 and 40 to 44: granting the organizer role. */
class GrantOrganizerTests extends ManagementApiTest {

	private Person boss;

	@BeforeEach
	void arrange() {
		boss = admin();
	}

	private MvcTestResult grant(String email) {
		return post(boss, "/api/admin/organizers", "{\"email\": \"" + email + "\"}");
	}

	@Test
	void aBuyerBecomesAnOrganizerAndUsesTheRoleAfterLoggingInAgain() {
		Person ana = buyer();
		assertThat(get(ana, "/api/organizer/venues")).hasStatus(403);

		MvcTestResult result = grant(ana.email());

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.role")).isEqualTo("ORGANIZER");
		assertThat(text(result, "$.email")).isEqualTo(ana.email());
		assertThat(longOf(result, "$.id")).isEqualTo(ana.id());
		assertThat(body(result)).doesNotContain("password");
		Person again = login(ana.email());
		assertThat(text(get(again, "/api/auth/me"), "$.role")).isEqualTo("ORGANIZER");
		assertThat(get(again, "/api/organizer/venues")).hasStatusOk();
		assertThat(post(again, "/api/organizer/events", validBody(newVenue()).json())).hasStatus(201);
	}

	@Test
	void someoneWhoIsAlreadyAnOrganizerGetsOkWithNoChange() {
		Person ana = organizer();

		MvcTestResult result = grant(ana.email());

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.role")).isEqualTo("ORGANIZER");
	}

	@Test
	void anAdministratorCannotBeChanged() {
		Person other = admin();

		MvcTestResult result = grant(other.email());

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("CANNOT_CHANGE_ADMIN");
		assertThat(text(get(login(other.email()), "/api/auth/me"), "$.role")).isEqualTo("ADMIN");
	}

	@Test
	void anEmailThatDoesNotExistIsNotFound() {
		MvcTestResult result = grant("nobody@mail.com");

		assertThat(result).hasStatus(404);
		assertThat(code(result)).isEqualTo("ACCOUNT_NOT_FOUND");
	}

	@Test
	void aMissingOrInvalidEmailIsAValidationError() {
		for (String json : new String[] { "{}", "{\"email\": \"\"}", "{\"email\": \"not-an-email\"}" }) {
			MvcTestResult result = post(boss, "/api/admin/organizers", json);
			assertThat(result).hasStatus(400);
			assertThat(code(result)).isEqualTo("VALIDATION_ERROR");
		}
	}

	@Test
	void theEmailIsComparedIgnoringCase() {
		Person ana = buyer();

		MvcTestResult result = grant(ana.email().toUpperCase());

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.email")).isEqualTo(ana.email());
		assertThat(text(get(login(ana.email()), "/api/auth/me"), "$.role")).isEqualTo("ORGANIZER");
	}

}
