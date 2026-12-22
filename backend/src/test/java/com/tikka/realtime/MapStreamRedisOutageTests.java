package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/**
 * Case 18: Redis stops answering (its container is paused). The open connections stay open and
 * keep receiving pings; when Redis is back, new changes arrive again.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.realtime.heartbeat=PT1S", "spring.data.redis.timeout=PT1S" })
class MapStreamRedisOutageTests extends RealtimeApiTest {

	private boolean paused;

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
	}

	@AfterEach
	void resumeRedis() {
		if (paused) {
			resume();
		}
	}

	private void pauseRedis() {
		redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();
		paused = true;
	}

	private void resume() {
		redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
		paused = false;
	}

	@Test
	void theConnectionStaysOpenAndKeepsReceivingPingsWhileRedisDoesNotRespond() {
		SseClient map = mapOf(show.eventId());
		map.awaitPings(1, Duration.ofSeconds(8));
		int before = map.pings().size();

		pauseRedis();

		map.awaitPings(before + 3, Duration.ofSeconds(15));
		assertThat(map.isOpen()).isTrue();
	}

	@Test
	void thePersonalStreamAlsoStaysOpenWithPingsWhileRedisDoesNotRespond() {
		SseClient mine = streamOf(ana);
		mine.awaitPings(1, Duration.ofSeconds(8));
		int before = mine.pings().size();

		pauseRedis();

		mine.awaitPings(before + 3, Duration.ofSeconds(15));
		assertThat(mine.isOpen()).isTrue();
	}

	/**
	 * After Redis comes back the application may need a moment to subscribe again, so a change made
	 * in that instant can be lost. The spec promises that NEW changes arrive again: reserve and
	 * release until one arrives, for up to 30 s.
	 */
	@Test
	void whenRedisComesBackNewChangesArriveAgain() {
		SseClient map = mapOf(show.eventId());
		pauseRedis();
		map.awaitPings(map.pings().size() + 2, Duration.ofSeconds(15));
		resume();

		Instant giveUp = Instant.now().plusSeconds(30);
		Event arrived = null;
		while (arrived == null && Instant.now().isBefore(giveUp)) {
			var attempt = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
			if (attempt.getResponse().getStatus() == 201) {
				arrived = heldWithin(map, Duration.ofSeconds(3));
				if (arrived == null) {
					release(ana, idOf(attempt));
				}
			}
			else {
				sleep(500);
			}
		}

		assertThat(arrived).as("a change made after Redis came back").isNotNull();
		assertSeats(arrived, show.zoneId(), "HELD", show.seat(0));
		assertThat(map.isOpen()).isTrue();
	}

	/** The next HELD message within the time, skipping late messages of earlier attempts; null if none. */
	private static Event heldWithin(SseClient map, Duration timeout) {
		Instant deadline = Instant.now().plus(timeout);
		while (Instant.now().isBefore(deadline)) {
			try {
				Event event = map.next(Duration.between(Instant.now(), deadline));
				if (event.name().equals("seats") && event.text("$.status").equals("HELD")) {
					return event;
				}
			}
			catch (AssertionError nothingMore) {
				return null;
			}
		}
		return null;
	}

	private static String idOf(org.springframework.test.web.servlet.assertj.MvcTestResult created) {
		return text(created, "$.id");
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

}
