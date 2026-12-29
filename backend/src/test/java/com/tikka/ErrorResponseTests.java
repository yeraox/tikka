package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;

/** Every API error is a ProblemDetail carrying a stable code the frontend can translate. */
class ErrorResponseTests extends IntegrationTest {

	private static final String PASSWORD = "correct horse";

	private MockMvcRequestBuilder post(String uri, String email, String password) {
		return withCsrf(mvc.post().uri(uri)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password));
	}

	private void assertProblem(MockMvcRequestBuilder request, int status, String code) {
		assertThat(request).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.bodyJson().isLenientlyEqualTo("{\"status\": %d, \"code\": \"%s\"}".formatted(status, code));
	}

	@Test
	void invalidInputIsA400WithValidationErrorCode() {
		assertProblem(post("/api/auth/register", "not-an-email", PASSWORD), 400, "VALIDATION_ERROR");
	}

	@Test
	void wrongCredentialsAreA401WithInvalidCredentialsCode() {
		assertProblem(post("/api/auth/login", "nobody@mail.com", PASSWORD), 401, "INVALID_CREDENTIALS");
	}

	@Test
	void missingSessionIsA401WithAuthenticationRequiredCode() {
		assertProblem(mvc.get().uri("/api/auth/me"), 401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void missingCsrfTokenIsA403WithAccessDeniedCode() {
		assertProblem(mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"a@mail.com\", \"password\": \"%s\"}".formatted(PASSWORD)),
				403, "ACCESS_DENIED");
	}

	@Test
	void unknownEventIsA404WithEventNotFoundCode() {
		assertProblem(mvc.get().uri("/api/events/{id}", 999999), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void duplicateEmailIsA409WithEmailAlreadyRegisteredCode() {
		assertThat(post("/api/auth/register", "ana@mail.com", PASSWORD)).hasStatus(201);

		assertProblem(post("/api/auth/register", "ana@mail.com", PASSWORD), 409, "EMAIL_ALREADY_REGISTERED");
	}

	// Phase 11, case 97: also what the framework answers before reaching a controller.

	@Test
	void anAddressThatDoesNotExistCarriesACode() {
		assertProblem(mvc.get().uri("/api/events/1/nothing"), 404, "NOT_FOUND");
	}

	@Test
	void aMethodThatIsNotAllowedCarriesACode() {
		assertThat(post("/api/auth/register", "ana@mail.com", PASSWORD)).hasStatus(201);
		var session = mvc.perform(post("/api/auth/login", "ana@mail.com", PASSWORD)).getResponse().getCookie("SESSION");

		assertProblem(withCsrf(mvc.delete().uri("/api/events/1")).cookie(session), 405, "METHOD_NOT_ALLOWED");
	}

	@Test
	void aBodyThatIsNotJsonCarriesACode() {
		assertProblem(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_XML).content("<a/>"),
				415, "UNSUPPORTED_MEDIA_TYPE");
	}

}
