package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;

import javax.sql.DataSource;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/** Phase 11, case 89. Over a real connection: the container's own error handling is part of what is tested. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InternalErrorTests extends IntegrationTest {

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private DataSource dataSource;

	@Test
	void anInternalErrorIsNotToldToAVisitorAsHavingToSignIn() throws Exception {
		jdbc.execute("ALTER TABLE venue RENAME TO venue_gone");
		try (HttpClient http = HttpClient.newHttpClient()) {
			HttpResponse<String> response = http.send(
					HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/events")).build(),
					HttpResponse.BodyHandlers.ofString());

			assertThat(response.statusCode()).isEqualTo(500);
			assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("INTERNAL_ERROR");
			assertThat(response.body()).doesNotContainIgnoringCase("venue").doesNotContain("Exception");
		}
		finally {
			jdbc.execute("ALTER TABLE venue_gone RENAME TO venue");
		}
	}

	// Phase 11, case 98
	@Test
	void aBrokenFormWithFilesIsTheClientsMistakeNotOurs() throws Exception {
		try (HttpClient http = HttpClient.newBuilder().build()) {
			HttpResponse<String> response = http.send(
					HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
							.header("Content-Type", "multipart/form-data").header("Cookie", "XSRF-TOKEN=t").header("X-XSRF-TOKEN", "t")
							.POST(HttpRequest.BodyPublishers.ofString("a=1")).build(),
					HttpResponse.BodyHandlers.ofString());

			assertThat(response.statusCode()).isEqualTo(415);
			assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
		}
	}

	// Phase 11, case 102: signing out in one tab while another one waits for an answer
	@RepeatedTest(5)
	void aRequestWhoseSessionEndsHalfWayIsNotOurErrorAndDoesNotBringTheSessionBack() throws Exception {
		String credentials = "{\"email\": \"ana@mail.com\", \"password\": \"correct horse\"}";
		try (HttpClient http = HttpClient.newHttpClient(); Connection other = dataSource.getConnection()) {
			assertThat(post(http, "/api/auth/register", credentials, "").statusCode()).isEqualTo(201);
			String session = post(http, "/api/auth/login", credentials, "").headers().allValues("Set-Cookie").stream()
					.filter(cookie -> cookie.startsWith("SESSION=")).findFirst().orElseThrow().split(";")[0];
			other.setAutoCommit(false);
			other.createStatement().execute("LOCK TABLE account IN ACCESS EXCLUSIVE MODE");

			var waiting = http.sendAsync(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/me"))
					.header("Cookie", session).build(), HttpResponse.BodyHandlers.ofString());
			await().until(() -> jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) > 0);
			assertThat(post(http, "/api/auth/logout", "", session).statusCode()).isEqualTo(200);
			other.rollback();

			// It was asked while signed in, so it is answered; what it must not do is bring the session back.
			assertThat(waiting.get().statusCode()).isEqualTo(200);
			for (int i = 0; i < 20; i++) {
				var after = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/me"))
						.header("Cookie", session).build(), HttpResponse.BodyHandlers.ofString());
				assertThat(after.statusCode()).isEqualTo(401);
				assertThat(JsonPath.<String>read(after.body(), "$.code")).isEqualTo("AUTHENTICATION_REQUIRED");
			}
		}
	}

	private HttpResponse<String> post(HttpClient http, String path, String json, String session) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("Content-Type", "application/json").header("Cookie", "XSRF-TOKEN=t; " + session).header("X-XSRF-TOKEN", "t")
				.POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
	}

}
