package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;
import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/**
 * Base for the tests that open real SSE connections: the application runs on a real random port
 * (the HTTP API is still driven with MockMvc against the same application). Concrete classes
 * repeat {@code @SpringBootTest(webEnvironment = RANDOM_PORT, properties = ...)} with the
 * properties they need. Everything has a hard timeout: nothing in here can hang.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION })
@Timeout(value = 120, unit = TimeUnit.SECONDS)
abstract class RealtimeApiTest extends PaymentApiTest {

	@Value("${local.server.port}")
	protected int port;

	@Autowired
	protected PostgreSQLContainer postgresContainer;

	@Autowired
	@Qualifier("redisContainer")
	protected GenericContainer<?> redisContainer;

	private final List<SseClient> clients = new ArrayList<>();

	@AfterEach
	void closeStreams() {
		clients.forEach(SseClient::close);
		clients.clear();
	}

	// ---------------------------------------------------------------- opening streams

	/** Opens a connection and keeps it for closing at the end of the test, whatever the answer. */
	protected SseClient connect(int serverPort, String path, String session) {
		SseClient client = SseClient.open(serverPort, path, session);
		clients.add(client);
		return client;
	}

	/** Opens the map of an event, requires 200 and consumes the {@code ready} event. */
	protected SseClient mapOf(long eventId) {
		return mapOf(port, eventId);
	}

	protected SseClient mapOf(int serverPort, long eventId) {
		SseClient client = connect(serverPort, "/api/events/" + eventId + "/stream", null);
		assertThat(client.status()).as("status of the map stream of event " + eventId).isEqualTo(200);
		assertReady(client);
		return client;
	}

	/** Opens the personal stream of a buyer, requires 200 and consumes the {@code ready} event. */
	protected SseClient streamOf(Buyer buyer) {
		return streamOf(port, buyer);
	}

	protected SseClient streamOf(int serverPort, Buyer buyer) {
		SseClient client = connect(serverPort, "/api/me/stream", buyer.session().getValue());
		assertThat(client.status()).as("status of the personal stream of " + buyer.email()).isEqualTo(200);
		assertReady(client);
		return client;
	}

	protected static void assertReady(SseClient client) {
		Event first = client.next();
		assertThat(first.name()).isEqualTo("ready");
		assertThat(first.data()).isEqualToIgnoringWhitespace("{}");
	}


	// ---------------------------------------------------------------- reading events

	/** The next event must be {@code seats} for the zone, with the status and exactly these seats. */
	protected static void expectSeats(SseClient client, long zoneId, String status, long... seatIds) {
		assertSeats(client.next(), zoneId, status, seatIds);
	}

	protected static void assertSeats(Event event, long zoneId, String status, long... seatIds) {
		assertThat(event.name()).as("event %s", event).isEqualTo("seats");
		assertThat(event.number("$.zoneId")).as("zoneId of %s", event).isEqualTo(zoneId);
		assertThat(event.text("$.status")).as("status of %s", event).isEqualTo(status);
		assertThat(event.longs("$.seatIds")).as("seatIds of %s", event)
				.containsExactlyInAnyOrder(java.util.Arrays.stream(seatIds).boxed().toArray(Long[]::new));
	}

	/** The next event must be {@code places} for the zone, with these counts. */
	protected static void expectPlaces(SseClient client, long zoneId, int held, int sold) {
		assertPlaces(client.next(), zoneId, held, sold);
	}

	protected static void assertPlaces(Event event, long zoneId, int held, int sold) {
		assertThat(event.name()).as("event %s", event).isEqualTo("places");
		assertThat(event.number("$.zoneId")).as("zoneId of %s", event).isEqualTo(zoneId);
		assertThat(event.number("$.held")).as("held of %s", event).isEqualTo(held);
		assertThat(event.number("$.sold")).as("sold of %s", event).isEqualTo(sold);
	}

	protected static void expectOrder(SseClient client, String orderId, String status, boolean canRetry) {
		Event event = client.next();
		assertThat(event.name()).as("event %s", event).isEqualTo("order");
		assertThat(event.text("$.orderId")).isEqualTo(orderId);
		assertThat(event.text("$.status")).as("status of %s", event).isEqualTo(status);
		assertThat(event.flag("$.canRetry")).as("canRetry of %s", event).isEqualTo(canRetry);
	}

	protected static String problemCode(String body) {
		try {
			return JsonPath.read(body, "$.code");
		}
		catch (RuntimeException e) {
			throw new AssertionError("expected a problem detail with a code but the body was: '" + body + "'", e);
		}
	}

	protected static Duration seconds(int seconds) {
		return Duration.ofSeconds(seconds);
	}

}
