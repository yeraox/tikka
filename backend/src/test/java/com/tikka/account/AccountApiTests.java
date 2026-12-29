package com.tikka.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import jakarta.servlet.http.Cookie;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;

import com.tikka.IntegrationTest;

class AccountApiTests extends IntegrationTest {

	private static final String PASSWORD = "correct horse";

	@Autowired
	private SessionRepository<? extends Session> sessions;

	private static <S extends Session> String newSessionId(SessionRepository<S> repository) {
		S session = repository.createSession();
		repository.save(session);
		return session.getId();
	}

	private static Cookie sessionCookie(String sessionId) {
		return new Cookie("SESSION", Base64.getEncoder().encodeToString(sessionId.getBytes(StandardCharsets.UTF_8)));
	}

	private MockMvcRequestBuilder register(String json) {
		return withCsrf(mvc.post().uri("/api/auth/register")).contentType(MediaType.APPLICATION_JSON).content(json);
	}

	private MockMvcRequestBuilder login(String json) {
		return withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON).content(json);
	}

	private Cookie sessionCookieAfterLoginAs(String email, String password) {
		return mvc.perform(login(credentials(email, password))).getResponse().getCookie("SESSION");
	}

	private static String credentials(String email, String password) {
		return "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password);
	}

	@Test
	void registeringWithNewEmailCreatesABuyerAccount() {
		assertThat(register(credentials("ana@mail.com", PASSWORD)))
				.hasStatus(201)
				.bodyJson().isLenientlyEqualTo("{\"email\": \"ana@mail.com\", \"role\": \"BUYER\"}");
	}

	@Test
	void accountIsAlwaysABuyerEvenIfTheRequestAsksForAnotherRole() {
		assertThat(register("{\"email\": \"eva@mail.com\", \"password\": \"%s\", \"role\": \"ADMIN\"}".formatted(PASSWORD)))
				.hasStatus(201)
				.bodyJson().isLenientlyEqualTo("{\"role\": \"BUYER\"}");
	}

	@Test
	void registeringAnEmailThatExistsIsAConflict() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(409);
	}

	@Test
	void emailsAreComparedIgnoringCase() {
		assertThat(register(credentials("Ana@Mail.com", PASSWORD)))
				.hasStatus(201)
				.bodyJson().isLenientlyEqualTo("{\"email\": \"ana@mail.com\"}");

		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(409);
	}

	@Test
	void simultaneousRegistrationsWithTheSameEmailCreateASingleAccount() throws Exception {
		int attempts = 8;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(attempts);
		List<Future<Integer>> results = new ArrayList<>();
		for (int i = 0; i < attempts; i++) {
			results.add(pool.submit(() -> {
				start.await();
				return mvc.perform(register(credentials("ana@mail.com", PASSWORD))).getResponse().getStatus();
			}));
		}
		start.countDown();
		List<Integer> statuses = new ArrayList<>();
		for (Future<Integer> result : results) {
			statuses.add(result.get());
		}
		pool.shutdown();

		assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
		assertThat(statuses).filteredOn(status -> status == 409).hasSize(attempts - 1);
	}

	@Test
	void emailWithInvalidFormatIsRejected() {
		assertThat(register(credentials("not-an-email", PASSWORD))).hasStatus(400);
	}

	@Test
	void passwordShorterThanEightCharactersIsRejected() {
		assertThat(register(credentials("ana@mail.com", "short12"))).hasStatus(400);
	}

	@Test
	void passwordLongerThanSixtyFourCharactersIsRejected() {
		assertThat(register(credentials("ana@mail.com", "x".repeat(65)))).hasStatus(400);
	}

	// Phase 11, case 92: the hash takes 72 bytes, and an "ñ" is two
	@Test
	void aPasswordLongerThanSeventyTwoBytesIsRejected() {
		assertThat(register(credentials("ana@mail.com", "ñ".repeat(37)))).hasStatus(400)
				.bodyJson().isLenientlyEqualTo("{\"code\": \"VALIDATION_ERROR\", \"fields\": [\"password\"]}");
		assertThat(register(credentials("ana@mail.com", "ñ".repeat(36)))).hasStatus(201);
	}

	// Phase 11, case 93
	@Test
	void anEmailLongerThanTwoHundredFiftyFourCharactersIsRejected() {
		String domain = ("d".repeat(60) + ".").repeat(4) + "com"; // 247 characters
		assertThat(register(credentials("a".repeat(7) + "@" + domain, PASSWORD))).hasStatus(400)
				.bodyJson().isLenientlyEqualTo("{\"code\": \"VALIDATION_ERROR\", \"fields\": [\"email\"]}");
		assertThat(register(credentials("a".repeat(6) + "@" + domain, PASSWORD))).hasStatus(201);
	}

	@Test
	void responsesNeverExposeThePasswordOrItsHash() {
		assertThat(register(credentials("ana@mail.com", PASSWORD)))
				.hasStatus(201)
				.bodyText().doesNotContainIgnoringCase("password").doesNotContain(PASSWORD).doesNotContain("{bcrypt}");
	}

	@Test
	void loggingInWithCorrectCredentialsOpensASessionThatMeRecognizes() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		assertThat(login(credentials("ana@mail.com", PASSWORD)))
				.hasStatusOk()
				.bodyJson().isLenientlyEqualTo("{\"email\": \"ana@mail.com\", \"role\": \"BUYER\"}");

		Cookie session = sessionCookieAfterLoginAs("ana@mail.com", PASSWORD);
		assertThat(session).isNotNull();
		assertThat(mvc.get().uri("/api/auth/me").cookie(session))
				.hasStatusOk()
				.bodyJson().isLenientlyEqualTo("{\"email\": \"ana@mail.com\", \"role\": \"BUYER\"}");
	}

	@Test
	void loggingInWithAWrongPasswordIsUnauthorized() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		assertThat(login(credentials("ana@mail.com", "wrong password"))).hasStatus(401);
	}

	@Test
	void unknownEmailGetsTheSameResponseAsAWrongPassword() throws Exception {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		String wrongPassword = mvc.perform(login(credentials("ana@mail.com", "wrong password")))
				.getResponse().getContentAsString();
		var unknownEmail = mvc.perform(login(credentials("nobody@mail.com", "wrong password"))).getResponse();

		assertThat(unknownEmail.getStatus()).isEqualTo(401);
		assertThat(unknownEmail.getContentAsString()).isEqualTo(wrongPassword);
	}

	@Test
	void meWithoutASessionIsUnauthorized() {
		assertThat(mvc.get().uri("/api/auth/me")).hasStatus(401);
	}

	@Test
	void afterLoggingOutTheOldCookieNoLongerWorks() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);
		Cookie session = sessionCookieAfterLoginAs("ana@mail.com", PASSWORD);
		assertThat(mvc.get().uri("/api/auth/me").cookie(session)).hasStatusOk();

		assertThat(withCsrf(mvc.post().uri("/api/auth/logout")).cookie(session)).hasStatusOk();

		assertThat(mvc.get().uri("/api/auth/me").cookie(session)).hasStatus(401);
	}

	@Test
	void loggingInIssuesANewSessionIdentifier() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);
		Cookie planted = sessionCookie(newSessionId(sessions));

		Cookie issued = mvc.perform(login(credentials("ana@mail.com", PASSWORD)).cookie(planted))
				.getResponse().getCookie("SESSION");

		assertThat(issued).isNotNull();
		assertThat(issued.getValue()).isNotEqualTo(planted.getValue());
		assertThat(mvc.get().uri("/api/auth/me").cookie(planted)).hasStatus(401);
		assertThat(mvc.get().uri("/api/auth/me").cookie(issued)).hasStatusOk();
	}

	@Test
	void sessionCookieIsHttpOnlyAndSameSiteLax() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		var headers = mvc.perform(login(credentials("ana@mail.com", PASSWORD))).getResponse().getHeaders("Set-Cookie");

		assertThat(headers).filteredOn(header -> header.startsWith("SESSION="))
				.singleElement().asString().contains("HttpOnly").contains("SameSite=Lax");
	}

	@Test
	void postWithoutCsrfTokenIsForbidden() {
		assertThat(mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(credentials("ana@mail.com", PASSWORD))).hasStatus(403);
	}

	@Test
	void frontendCanObtainTheCsrfTokenFromACookieAndUseItToLogIn() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);

		Cookie token = mvc.perform(mvc.get().uri("/api/events")).getResponse().getCookie("XSRF-TOKEN");

		assertThat(token).isNotNull();
		assertThat(mvc.post().uri("/api/auth/login").cookie(token).header("X-XSRF-TOKEN", token.getValue())
				.contentType(MediaType.APPLICATION_JSON).content(credentials("ana@mail.com", PASSWORD)))
				.hasStatusOk();
	}

	// Phase 11, case 100: the role can change while the session is open
	@Test
	void aBuyerMadeOrganizerIsOneInTheSessionThatWasAlreadyOpen() {
		assertThat(register(credentials("ana@mail.com", PASSWORD))).hasStatus(201);
		Cookie session = sessionCookieAfterLoginAs("ana@mail.com", PASSWORD);
		jdbc.update("UPDATE account SET role = 'ORGANIZER' WHERE email = 'ana@mail.com'");

		assertThat(mvc.get().uri("/api/auth/me").cookie(session)).hasStatusOk()
				.bodyJson().isLenientlyEqualTo("{\"role\": \"ORGANIZER\"}");

		assertThat(mvc.get().uri("/api/organizer/events").cookie(session)).hasStatusOk();
		assertThat(mvc.get().uri("/api/reservations").cookie(session)).hasStatus(403);
	}

}
