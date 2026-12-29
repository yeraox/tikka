package com.tikka.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, case 157: the name shown and the password. */
class ProfileTests extends ManagementApiTest {

	private static final String NEW = "another horse";

	private Person ana;

	@BeforeEach
	void arrange() {
		ana = buyer();
	}

	private MvcTestResult changePassword(Person who, String current, String next) {
		return post(who, "/api/auth/password", "{\"current\": \"%s\", \"next\": \"%s\"}".formatted(current, next));
	}

	private int signIn(String password) {
		return post(ANONYMOUS, "/api/auth/login", "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(ana.email(), password))
				.getResponse().getStatus();
	}

	@Test
	void theNameShownIsKeptAndCanBeRemoved() {
		assertThat(put(ana, "/api/auth/me", "{\"displayName\": \"  Ana Núñez \"}")).hasStatusOk();
		assertThat(text(get(ana, "/api/auth/me"), "$.displayName")).isEqualTo("Ana Núñez");

		assertThat(put(ana, "/api/auth/me", "{\"displayName\": \"\"}")).hasStatusOk();
		assertThat((Object) list(get(ana, "/api/auth/me"), "$..displayName").getFirst()).isNull();
	}

	@Test
	void aNameTooLongOrUnreadableIsRefused() {
		assertThat(put(ana, "/api/auth/me", "{\"displayName\": \"" + "a".repeat(61) + "\"}")).hasStatus(400);
		assertThat(put(ana, "/api/auth/me", "{\"displayName\": \"a\\nb\"}")).hasStatus(400);
	}

	@Test
	void withTheCurrentPasswordItIsChanged() {
		assertThat(changePassword(ana, PASSWORD, NEW)).hasStatus(204);

		assertThat(signIn(PASSWORD)).isEqualTo(401);
		assertThat(signIn(NEW)).isEqualTo(200);
	}

	@Test
	void withoutTheCurrentPasswordItIsNot() {
		MvcTestResult result = changePassword(ana, "wrong horse", NEW);

		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("WRONG_PASSWORD");
		assertThat(signIn(PASSWORD)).isEqualTo(200);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "short", "ñññññññññññññññññññññññññññññññññññññññ" })
	void theNewOneFollowsTheRulesOfRegistration(String next) {
		assertThat(changePassword(ana, PASSWORD, next)).hasStatus(400);
	}

	@Test
	void theOtherSessionsAreClosedAndThisOneGoesOn() {
		Person elsewhere = login(ana.email());

		assertThat(changePassword(ana, PASSWORD, NEW)).hasStatus(204);

		assertThat(get(elsewhere, "/api/auth/me")).hasStatus(401);
		assertThat(get(ana, "/api/auth/me")).hasStatusOk();
	}

	@Test
	void itNeedsASession() {
		assertThat(changePassword(ANONYMOUS, PASSWORD, NEW)).hasStatus(401);
		assertThat(put(ANONYMOUS, "/api/auth/me", "{\"displayName\": \"x\"}")).hasStatus(401);
	}

}
