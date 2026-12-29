package com.tikka.realtime;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;

/**
 * A minimal Server-Sent Events client for tests: a real HTTP connection read line by line on a
 * background thread. Events go into a thread-safe queue. Every wait has a hard timeout, so a
 * missing event fails the test instead of hanging it.
 *
 * <p>
 * Pings are kept apart from the rest: {@link #next} and {@link #expectNothing} skip them, and the
 * ping helpers look only at them.
 */
public final class SseClient implements AutoCloseable {

	/** How long a test waits for something that must arrive. */
	public static final Duration ARRIVES = Duration.ofSeconds(10);

	/** How long a test watches to be sure that something does NOT arrive. */
	public static final Duration QUIET = Duration.ofMillis(1500);

	/** One SSE message. {@code receivedAt} is the client clock when its last line arrived. */
	public record Event(String name, String data, Instant receivedAt) {

		public String text(String jsonPath) {
			return JsonPath.read(data, jsonPath);
		}

		public long number(String jsonPath) {
			Number value = JsonPath.read(data, jsonPath);
			return value.longValue();
		}

		public boolean flag(String jsonPath) {
			return JsonPath.read(data, jsonPath);
		}

		public List<Long> longs(String jsonPath) {
			List<Number> values = JsonPath.read(data, jsonPath);
			return values.stream().map(Number::longValue).toList();
		}

		@Override
		public String toString() {
			return name + " " + data;
		}
	}

	private final HttpClient http;

	private final HttpResponse<InputStream> response;

	private final LinkedBlockingQueue<Event> queue = new LinkedBlockingQueue<>();

	private final List<Event> everything = new CopyOnWriteArrayList<>();

	private final StringBuilder errorBody = new StringBuilder();

	private final Thread reader;

	private volatile boolean closed;

	private volatile boolean ended;

	private SseClient(HttpClient http, HttpResponse<InputStream> response) {
		this.http = http;
		this.response = response;
		this.reader = Thread.ofPlatform().daemon().name("sse-reader").start(this::read);
	}

	/**
	 * Connects to {@code /...} on the local port, as a browser's EventSource does (Accept:
	 * text/event-stream). {@code sessionCookie} is the value of the SESSION cookie, or null for no
	 * session. Returns as soon as the response headers arrive, whatever the status.
	 */
	public static SseClient open(int port, String path, String sessionCookie) {
		return open(port, path, sessionCookie, null);
	}

	/** Same, arriving through the proxy (Nginx) from a browser at {@code address}. */
	public static SseClient open(int port, String path, String sessionCookie, String address) {
		HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(Duration.ofSeconds(5)).build();
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("Accept", "text/event-stream").timeout(Duration.ofSeconds(10)).GET();
		if (sessionCookie != null) {
			request.header("Cookie", "SESSION=" + sessionCookie);
		}
		if (address != null) {
			request.header("X-Forwarded-For", address);
		}
		try {
			HttpResponse<InputStream> response = http.sendAsync(request.build(),
					HttpResponse.BodyHandlers.ofInputStream()).get(15, TimeUnit.SECONDS);
			return new SseClient(http, response);
		}
		catch (Exception e) {
			http.shutdownNow();
			throw new AssertionError("no response headers from " + path + " within 15 s: " + e, e);
		}
	}

	private void read() {
		try (BufferedReader lines = new BufferedReader(
				new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
			if (response.statusCode() != 200) {
				String line;
				while ((line = lines.readLine()) != null) {
					synchronized (errorBody) {
						errorBody.append(line);
					}
				}
				return;
			}
			String name = null;
			StringBuilder data = new StringBuilder();
			String line;
			while ((line = lines.readLine()) != null) {
				if (line.isEmpty()) {
					if (name != null || !data.isEmpty()) {
						Event event = new Event(name == null ? "message" : name, data.toString(), Instant.now());
						everything.add(event);
						if (!event.name().equals("ping")) {
							queue.add(event);
						}
					}
					name = null;
					data.setLength(0);
				}
				else if (line.startsWith(":")) {
					continue; // comment
				}
				else if (line.startsWith("event:")) {
					name = line.substring("event:".length()).strip();
				}
				else if (line.startsWith("data:")) {
					String value = line.substring("data:".length());
					data.append(value.startsWith(" ") ? value.substring(1) : value);
				}
			}
		}
		catch (IOException e) {
			// closed by us or by the server
		}
		finally {
			ended = true;
		}
	}

	// ---------------------------------------------------------------- the response

	public int status() {
		return response.statusCode();
	}

	public String contentType() {
		return response.headers().firstValue("Content-Type").orElse("");
	}

	/** The body of a non-200 response (the problem detail). */
	public String errorBody() {
		try {
			reader.join(5000);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		synchronized (errorBody) {
			return errorBody.toString();
		}
	}

	/** True while the connection is open: the server has not closed it and the test has not either. */
	public boolean isOpen() {
		return !ended && !closed;
	}

	// ---------------------------------------------------------------- events other than ping

	/** The next event that is not a ping, within {@link #ARRIVES}. */
	public Event next() {
		return next(ARRIVES);
	}

	public Event next(Duration timeout) {
		try {
			Event event = queue.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
			if (event == null) {
				throw new AssertionError("no event arrived within " + timeout + " (open=" + isOpen()
						+ ", received so far: " + everything + ")");
			}
			return event;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("interrupted while waiting for an event", e);
		}
	}

	/** The next {@code count} events that are not pings, in the order they arrived. */
	public List<Event> next(int count) {
		List<Event> events = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			events.add(next());
		}
		return events;
	}

	/** Fails if any event other than a ping arrives within {@link #QUIET}. */
	public void expectNothing() {
		expectNothing(QUIET);
	}

	public void expectNothing(Duration window) {
		try {
			Event unexpected = queue.poll(window.toMillis(), TimeUnit.MILLISECONDS);
			if (unexpected != null) {
				throw new AssertionError("nothing was expected but this arrived: " + unexpected);
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("interrupted while watching for silence", e);
		}
	}

	// ---------------------------------------------------------------- pings

	/** Pings received so far, with their arrival times. */
	public List<Event> pings() {
		return everything.stream().filter(event -> event.name().equals("ping")).toList();
	}

	/** Waits for {@code count} pings in total and returns them. */
	public List<Event> awaitPings(int count, Duration timeout) {
		Instant deadline = Instant.now().plus(timeout);
		while (pings().size() < count) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("expected " + count + " pings within " + timeout + " but got "
						+ pings().size() + " (open=" + isOpen() + ")");
			}
			sleep(50);
		}
		return pings().subList(0, count);
	}

	/** Every event received so far, pings included, in arrival order. */
	public List<Event> received() {
		return List.copyOf(everything);
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("interrupted", e);
		}
	}

	@Override
	public void close() {
		closed = true;
		try {
			response.body().close();
		}
		catch (IOException e) {
			// already gone
		}
		http.shutdownNow();
		reader.interrupt();
	}

}
