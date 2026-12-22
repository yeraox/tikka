package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("demo")
class DemoDataTests extends IntegrationTest {

	@Autowired
	private DemoData demoData;

	@Test
	void demoDataProvidesApprovedEventsAndAccountsThatCanLogIn() {
		demoData.load();

		assertThat(mvc.get().uri("/api/events")).hasStatusOk()
				.bodyJson().extractingPath("$.length()").asNumber().satisfies(count -> assertThat(count.intValue()).isGreaterThanOrEqualTo(5));
		assertThat(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"buyer@tikka.test\", \"password\": \"demo-password\"}"))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("{\"role\": \"BUYER\"}");
		assertThat(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"admin@tikka.test\", \"password\": \"demo-password\"}"))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("{\"role\": \"ADMIN\"}");
	}

	@Test
	void loadingTheDemoDataTwiceDoesNotDuplicateIt() {
		demoData.load();
		int events = jdbc.queryForObject("SELECT count(*) FROM event", Integer.class);

		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM event", Integer.class)).isEqualTo(events);
	}

}
