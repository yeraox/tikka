package com.tikka.order;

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
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.GenericContainer;

/**
 * Case 31: Redis stops answering (its container is paused) when paying. The request is built
 * before the pause because building one fetches a CSRF cookie.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION, "spring.data.redis.timeout=PT1S" })
class RedisOutagePaymentTests extends OrderApiTest {

	@Autowired
	@Qualifier("redisContainer")
	private GenericContainer<?> redisContainer;

	private boolean paused;

	private SeatedEvent show;

	private Buyer ana;

	private String reservation;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		ana = newBuyer();
		reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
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

	private void awaitRedisBack() {
		Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250))
				.untilAsserted(() -> assertThat(seatList(show.eventId(), show.zoneId())).hasStatusOk());
	}

	@Test
	void payingWhileRedisDoesNotRespondIsServiceUnavailable() {
		MockMvcRequestBuilder request = payRequest(ana, reservation, APPROVED_CARD);

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void payingWhileRedisDoesNotRespondCreatesNoOrderSoTheLaterPaymentIsTheFirstAttempt() throws InterruptedException {
		MockMvcRequestBuilder request = payRequest(ana, reservation, APPROVED_CARD);
		pauseRedis();
		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");

		resumeRedis();
		awaitRedisBack();
		Thread.sleep(1000); // time for any command left in flight to be applied, if the service lets one through

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);
		assertThat(paid).hasStatus(202);
		assertThat(number(paid, "$.attempt")).isEqualTo(1);
	}

	@Test
	void payingWhileRedisDoesNotRespondChargesNothingSoNoTicketExistsAfterwards() throws InterruptedException {
		MockMvcRequestBuilder request = payRequest(ana, reservation, APPROVED_CARD);
		pauseRedis();
		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");

		resumeRedis();
		awaitRedisBack();
		Thread.sleep(1500); // longer than the gateway delay: a charge that slipped through would be settled by now

		assertThat(ticketCodes(ana)).isEmpty();
	}

	@Test
	void afterTheOutageAPaymentCompletesNormally() {
		MockMvcRequestBuilder request = payRequest(ana, reservation, APPROVED_CARD);
		pauseRedis();
		mvc.perform(request);
		resumeRedis();
		awaitRedisBack();

		String orderId = payAccepted(ana, reservation, APPROVED_CARD);

		awaitStatus(ana, orderId, "PAID");
		assertThat(ticketCodes(ana)).hasSize(2);
	}

}
