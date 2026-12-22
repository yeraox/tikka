package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/** The test helper itself, against a tiny fake SSE server: it must read events, skip pings and never hang. */
class SseClientTests {

	private HttpServer server;

	private final CountDownLatch release = new CountDownLatch(1);

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/stream", exchange -> {
			exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				write(out, "event: ready\ndata: {}\n\n");
				write(out, ": a comment\n\n");
				write(out, "event: ping\ndata: {}\n\n");
				write(out, "event: seats\ndata: {\"zoneId\": 12, \"status\": \"HELD\", \"seatIds\": [101, 102]}\n\n");
				release.await(10, TimeUnit.SECONDS);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
		server.createContext("/missing", exchange -> {
			byte[] body = "{\"code\": \"EVENT_NOT_FOUND\"}".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(404, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		server.start();
	}

	@AfterEach
	void stopServer() {
		release.countDown();
		server.stop(0);
	}

	private static void write(OutputStream out, String text) throws IOException {
		out.write(text.getBytes(StandardCharsets.UTF_8));
		out.flush();
	}

	private int port() {
		return server.getAddress().getPort();
	}

	@Test
	void itReadsEventsInOrderAndSkipsPingsAndComments() {
		try (SseClient client = SseClient.open(port(), "/stream", null)) {
			assertThat(client.status()).isEqualTo(200);
			assertThat(client.contentType()).startsWith("text/event-stream");

			assertThat(client.next().name()).isEqualTo("ready");
			SseClient.Event seats = client.next();

			assertThat(seats.name()).isEqualTo("seats");
			assertThat(seats.number("$.zoneId")).isEqualTo(12);
			assertThat(seats.text("$.status")).isEqualTo("HELD");
			assertThat(seats.longs("$.seatIds")).containsExactly(101L, 102L);
			assertThat(client.pings()).hasSize(1);
		}
	}

	@Test
	void waitingForAnEventThatNeverComesFailsInsteadOfHanging() {
		try (SseClient client = SseClient.open(port(), "/stream", null)) {
			client.next();
			client.next();

			assertThatThrownBy(() -> client.next(Duration.ofMillis(300))).isInstanceOf(AssertionError.class);
		}
	}

	@Test
	void expectingSilenceFailsWhenSomethingArrives() {
		try (SseClient client = SseClient.open(port(), "/stream", null)) {
			assertThatThrownBy(() -> client.expectNothing(Duration.ofSeconds(2))).isInstanceOf(AssertionError.class)
					.hasMessageContaining("ready");
		}
	}

	@Test
	void expectingSilenceSucceedsWhenNothingArrives() {
		try (SseClient client = SseClient.open(port(), "/stream", null)) {
			client.next();
			client.next();

			client.expectNothing(Duration.ofMillis(300));
		}
	}

	@Test
	void aNon200ResponseExposesItsStatusAndBody() {
		try (SseClient client = SseClient.open(port(), "/missing", null)) {
			assertThat(client.status()).isEqualTo(404);
			assertThat(client.errorBody()).contains("EVENT_NOT_FOUND");
		}
	}

	@Test
	void closingTheClientEndsTheConnection() {
		SseClient client = SseClient.open(port(), "/stream", null);
		client.next();

		client.close();

		assertThat(client.isOpen()).isFalse();
	}

}
