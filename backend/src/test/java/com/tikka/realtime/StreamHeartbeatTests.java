package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/** Case 15 (and the same for the personal stream): a ping every configured heartbeat, here 1 s. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.realtime.heartbeat=PT1S" })
class StreamHeartbeatTests extends RealtimeApiTest {

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
	}

	private static void assertPingsEveryAboutASecond(List<Event> pings) {
		assertThat(pings).allSatisfy(ping -> {
			assertThat(ping.name()).isEqualTo("ping");
			assertThat(ping.data()).isEqualToIgnoringWhitespace("{}");
		});
		Duration firstGap = Duration.between(pings.get(0).receivedAt(), pings.get(1).receivedAt());
		Duration secondGap = Duration.between(pings.get(1).receivedAt(), pings.get(2).receivedAt());
		assertThat(firstGap).isBetween(Duration.ofMillis(500), Duration.ofMillis(2000));
		assertThat(secondGap).isBetween(Duration.ofMillis(500), Duration.ofMillis(2000));
	}

	@Test
	void theMapSendsAPingEveryHeartbeat() {
		SseClient map = mapOf(show.eventId());

		List<Event> pings = map.awaitPings(3, Duration.ofSeconds(8));

		assertPingsEveryAboutASecond(pings);
	}

	@Test
	void thePersonalStreamSendsAPingEveryHeartbeat() {
		SseClient mine = streamOf(newBuyer());

		List<Event> pings = mine.awaitPings(3, Duration.ofSeconds(8));

		assertPingsEveryAboutASecond(pings);
	}

	@Test
	void theFirstPingComesAfterReadyNotBeforeIt() {
		SseClient map = connect(port, "/api/events/" + show.eventId() + "/stream", null);

		map.awaitPings(1, Duration.ofSeconds(8));

		assertThat(map.received().get(0).name()).isEqualTo("ready");
	}

	@Test
	void pingsDoNotGetInTheWayOfChanges() {
		SseClient map = mapOf(show.eventId());
		map.awaitPings(2, Duration.ofSeconds(8));

		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
	}

}
