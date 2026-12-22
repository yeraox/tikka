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
 * A Redis blip while the gateway answers: Redis is paused right after paying is accepted and
 * resumed after the webhook has been processed (the gateway takes 2 s). PostgreSQL knows the
 * outcome, Redis missed it, and the periodic reconciliation (1 s) must heal it.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, "tikka.payment.gateway-delay=PT2S",
		"tikka.reconciliation.interval=PT1S", "spring.data.redis.timeout=PT1S" })
class RedisBlipPaymentTests extends OrderApiTest {

	private static final Duration HEAL_TIMEOUT = Duration.ofSeconds(15);

	private static final Duration CLEANUP_TIMEOUT = Duration.ofSeconds(30);

	@Autowired
	@Qualifier("redisContainer")
	private GenericContainer<?> redisContainer;

	private boolean paused;

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		party = generalEvent(10);
		ana = newBuyer();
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

	/** Resumes Redis after the gateway's answer (2 s) has been processed and Redis has timed out on it. */
	private void resumeAfterTheWebhook() throws InterruptedException {
		Thread.sleep(4500);
		resumeRedis();
		Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250))
				.untilAsserted(() -> assertThat(seatList(show.eventId(), show.zoneId())).hasStatusOk());
	}

	/** Pays while Redis is up, pauses it right after the 202 and resumes it once the webhook is done. */
	private String payWithARedisBlip(Buyer buyer, String reservation, String card) throws InterruptedException {
		MockMvcRequestBuilder request = payRequest(buyer, reservation, card);
		MvcTestResult paid = mvc.perform(request);
		assertThat(paid).hasStatus(202);
		pauseRedis();
		resumeAfterTheWebhook();
		return text(paid, "$.id");
	}

	// ---------------------------------------------------------------- approved

	@Test
	void aSaleMissedByRedisIsPaidAndHasItsTicketsOnceRedisIsBack() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		String orderId = payWithARedisBlip(ana, reservation, APPROVED_CARD);

		MvcTestResult settled = awaitStatus(ana, orderId, "PAID");
		assertThat(texts(settled, "$.tickets[*].code")).hasSize(2);
		assertThat(ticketCodes(ana)).hasSize(2);
	}

	@Test
	void aSaleMissedByRedisEndsWithTheSeatsSoldAndTheReservationGone() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		payWithARedisBlip(ana, reservation, APPROVED_CARD);

		Awaitility.await().atMost(HEAL_TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
						.containsEntry(show.seat(1), "SOLD").containsEntry(show.seat(2), "FREE"));
		assertReservationGone(ana, reservation);
	}

	@Test
	void aSoldSeatMissedByRedisCannotBeReservedByAnotherBuyerOnceItHealed() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payWithARedisBlip(ana, reservation, APPROVED_CARD);
		Awaitility.await().atMost(HEAL_TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD"));

		assertProblem(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "SEATS_UNAVAILABLE");
	}

	@Test
	void thePlacesOfAGeneralSaleMissedByRedisEndUpTakenOnceRedisIsBack() throws InterruptedException {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		String orderId = payWithARedisBlip(ana, reservation, APPROVED_CARD);

		Awaitility.await().atMost(HEAL_TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7));
		MvcTestResult settled = awaitStatus(ana, orderId, "PAID");
		assertThat(texts(settled, "$.tickets[*].code")).hasSize(3);
		assertReservationGone(ana, reservation);
	}

	// ---------------------------------------------------------------- declined

	@Test
	void aRejectionMissedByRedisStillLeavesTheOrderFailed() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		String orderId = payWithARedisBlip(ana, reservation, DECLINED_CARD);

		awaitStatus(ana, orderId, "FAILED");
		assertThat(ticketCodes(ana)).isEmpty();
	}

	@Test
	void aReservationLeftFrozenByARedisBlipIsCleanedUpAndItsSeatsAreFreeAgain() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payWithARedisBlip(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, orderId, "FAILED");

		Awaitility.await().atMost(CLEANUP_TIMEOUT).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
			assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
			assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
		});
	}

	@Test
	void afterTheCleanUpTheBuyerCanReserveTheSameSeatAgain() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		awaitStatus(ana, payWithARedisBlip(ana, reservation, DECLINED_CARD), "FAILED");
		Awaitility.await().atMost(CLEANUP_TIMEOUT).pollInterval(Duration.ofMillis(500)).untilAsserted(
				() -> assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty());

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	@Test
	void thePlacesOfAGeneralReservationLeftFrozenByARedisBlipAreGivenBack() throws InterruptedException {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		awaitStatus(ana, payWithARedisBlip(ana, reservation, DECLINED_CARD), "FAILED");

		Awaitility.await().atMost(CLEANUP_TIMEOUT).pollInterval(Duration.ofMillis(500)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10));
		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3))).hasStatus(201);
	}

}
