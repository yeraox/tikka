package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.testcontainers.containers.GenericContainer;

import com.tikka.PaymentApiTest;

/** Case 47: Redis stops answering (its container is paused): recommendations are 503, the catalog is fine. */
@SpringBootTest(properties = { PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY,
		PaymentApiTest.NO_RECONCILIATION, "spring.data.redis.timeout=PT1S" })
class RecommendationRedisOutageTests extends RecommendationApiTest {

	@Autowired
	@Qualifier("redisContainer")
	private GenericContainer<?> redisContainer;

	private boolean paused;

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
	}

	@AfterEach
	void resumeRedis() {
		if (paused) {
			redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
			paused = false;
		}
	}

	private void pauseRedis() {
		redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();
		paused = true;
	}

	private MockMvcRequestBuilder request(String query) {
		return mvc.get().uri("/api/events/{id}/recommendations?" + query, show.eventId());
	}

	@Test
	void withRedisNotRespondingRecommendationsAreServiceUnavailable() {
		MockMvcRequestBuilder request = request("quantity=2");

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void aGeneralZoneIsAlsoUnavailableWhileRedisDoesNotRespond() {
		GeneralEvent party = generalEvent(10);
		MockMvcRequestBuilder request = mvc.get().uri("/api/events/{id}/recommendations?quantity=2", party.eventId());

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void theCatalogKeepsAnsweringWhileRedisDoesNotRespond() {
		MockMvcRequestBuilder request = mvc.get().uri("/api/events/{id}", show.eventId());

		pauseRedis();

		assertThat(mvc.perform(request)).hasStatusOk();
	}

	@Test
	void whenRedisComesBackRecommendationsWorkAgain() {
		MockMvcRequestBuilder request = request("quantity=2");
		pauseRedis();
		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");

		redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
		paused = false;

		Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250))
				.untilAsserted(() -> assertThat(recommend(show.eventId(), "quantity=2")).hasStatusOk());
	}

}
