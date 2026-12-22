package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import com.tikka.PaymentApiTest;

/**
 * Case 16: at most 3 open connections in this copy. A short heartbeat (0.5 s) lets the server
 * notice a closed connection quickly.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.realtime.max-streams=3", "tikka.realtime.heartbeat=PT0.5S" })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD) // a closed connection frees its slot only when the server notices it: each test starts clean
class MapStreamCapacityTests extends RealtimeApiTest {

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
	}

	private String path() {
		return "/api/events/" + show.eventId() + "/stream";
	}

	/** Keeps trying (the server frees a slot when it notices the closed connection) until a connection is accepted. */
	private SseClient openWhenThereIsRoom() {
		SseClient[] accepted = new SseClient[1];
		Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(300)).untilAsserted(() -> {
			SseClient attempt = connect(port, path(), null);
			if (attempt.status() == 200) {
				accepted[0] = attempt;
			}
			assertThat(attempt.status()).isEqualTo(200);
		});
		return accepted[0];
	}

	private void assertTooManyStreams(SseClient rejected) {
		assertThat(rejected.status()).isEqualTo(503);
		assertThat(problemCode(rejected.errorBody())).isEqualTo("TOO_MANY_STREAMS");
	}

	@Test
	void theConnectionAfterTheLimitIsServiceUnavailable() {
		mapOf(show.eventId());
		mapOf(show.eventId());
		mapOf(show.eventId());

		assertTooManyStreams(connect(port, path(), null));
	}

	@Test
	void connectionsUpToTheLimitAreAccepted() {
		for (int i = 0; i < 3; i++) {
			SseClient client = connect(port, path(), null);
			assertThat(client.status()).isEqualTo(200);
			assertReady(client);
		}
	}

	@Test
	void closingAConnectionMakesRoomForAnother() {
		SseClient first = mapOf(show.eventId());
		mapOf(show.eventId());
		mapOf(show.eventId());
		assertTooManyStreams(connect(port, path(), null));

		first.close();

		SseClient replacement = openWhenThereIsRoom();
		assertReady(replacement);
	}

	@Test
	void rejectedConnectionsDoNotTakeASlot() {
		SseClient first = mapOf(show.eventId());
		mapOf(show.eventId());
		mapOf(show.eventId());
		assertTooManyStreams(connect(port, path(), null));
		assertTooManyStreams(connect(port, path(), null));
		first.close();
		openWhenThereIsRoom();

		assertTooManyStreams(connect(port, path(), null));
	}

	@Test
	void theLimitIsCountedAcrossEvents() {
		SeatedEvent other = seatedEvent(2);
		mapOf(show.eventId());
		mapOf(other.eventId());
		mapOf(show.eventId());

		assertTooManyStreams(connect(port, "/api/events/" + other.eventId() + "/stream", null));
	}

}
