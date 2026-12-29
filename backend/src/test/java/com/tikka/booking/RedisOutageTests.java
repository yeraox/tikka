package com.tikka.booking;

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

/**
 * Redis stops answering (its container is paused, not stopped: connections stay open and commands
 * hang). Reservations stop, the catalog keeps working. Requests are built before the pause because
 * building one fetches a CSRF cookie.
 */
@SpringBootTest(properties = "spring.data.redis.timeout=PT1S")
class RedisOutageTests extends BookingApiTest {

	@Autowired
	@Qualifier("redisContainer")
	private GenericContainer<?> redisContainer;

	private boolean paused;

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		ana = newBuyer();
	}

	@AfterEach
	void resumeRedis() {
		if (paused) {
			redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
			paused = false;
		}
	}

	/** Waits until the application talks to Redis again after the container was resumed. */
	private void awaitRedisBack() {
		Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(250))
				.untilAsserted(() -> assertThat(seatList(show.eventId(), show.zoneId())).hasStatusOk());
	}

	private void pauseRedis() {
		redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();
		paused = true;
	}

	@Test
	void reservingWhileRedisDoesNotRespondIsServiceUnavailable() {
		MockMvcRequestBuilder request = reserveRequest(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void listingMyReservationsWhileRedisDoesNotRespondIsServiceUnavailable() {
		MockMvcRequestBuilder request = as(ana, mvc.get().uri("/api/reservations"));

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void theAvailabilityOfAZoneWhileRedisDoesNotRespondIsServiceUnavailable() {
		MockMvcRequestBuilder request = mvc.get().uri("/api/events/{e}/zones/{z}/availability",
				show.eventId(), show.zoneId());

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void viewingAReservationWhileRedisDoesNotRespondIsServiceUnavailable() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		MockMvcRequestBuilder request = as(ana, mvc.get().uri("/api/reservations/{id}", id));

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void extendingAReservationWhileRedisDoesNotRespondIsServiceUnavailable() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		MockMvcRequestBuilder request = as(ana, mvc.post().uri("/api/reservations/{id}/extend", id));

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void releasingAReservationWhileRedisDoesNotRespondIsServiceUnavailable() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		MockMvcRequestBuilder request = as(ana, mvc.delete().uri("/api/reservations/{id}", id));

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void theSeatListOfAZoneWhileRedisDoesNotRespondIsServiceUnavailable() {
		MockMvcRequestBuilder request = mvc.get().uri("/api/events/{e}/zones/{z}/seats",
				show.eventId(), show.zoneId());

		pauseRedis();

		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void theEventDetailOfTheCatalogStaysOkAndNeverReportsReservationsUnavailable() {
		pauseRedis();

		assertThat(mvc.get().uri("/api/events/{id}", show.eventId())).hasStatusOk()
				.bodyText().doesNotContain("RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void aSeatRequestedDuringTheOutageIsStillFreeAfterRedisComesBack() throws InterruptedException {
		MockMvcRequestBuilder request = reserveRequest(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		pauseRedis();
		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");

		resumeRedis();
		awaitRedisBack();
		Thread.sleep(1000); // time for any command left in flight to be applied, if the service lets one through

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void aSeatRequestedDuringTheOutageCanBeReservedAfterRedisComesBack() {
		MockMvcRequestBuilder request = reserveRequest(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		pauseRedis();
		assertProblem(mvc.perform(request), 503, "RESERVATIONS_UNAVAILABLE");

		resumeRedis();
		awaitRedisBack();

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	// Phase 11, case 88
	@Test
	void theCatalogAlsoRespondsToWhoIsSignedIn() {
		pauseRedis();

		assertThat(mvc.get().uri("/api/events").cookie(ana.session())).hasStatusOk();
		assertThat(mvc.get().uri("/api/events/{id}", show.eventId()).cookie(ana.session())).hasStatusOk();
	}

	// Phase 11, case 88
	@Test
	void whatNeedsTheSessionIsServiceUnavailable() {
		MockMvcRequestBuilder checkout = as(ana, mvc.post().uri("/api/events/{id}/checkout", show.eventId()));

		pauseRedis();

		assertProblem(mvc.perform(mvc.get().uri("/api/tickets").cookie(ana.session())), 503, "RESERVATIONS_UNAVAILABLE");
		assertProblem(mvc.perform(mvc.get().uri("/api/auth/me").cookie(ana.session())), 503, "RESERVATIONS_UNAVAILABLE");
		assertProblem(mvc.perform(checkout), 503, "RESERVATIONS_UNAVAILABLE");
	}

	@Test
	void theCatalogKeepsRespondingWhileRedisDoesNotRespond() {
		pauseRedis();

		assertThat(mvc.get().uri("/api/events")).hasStatusOk();
		assertThat(mvc.get().uri("/api/events/{id}", show.eventId())).hasStatusOk();
	}

}
