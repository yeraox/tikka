package com.tikka.realtime;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.tikka.ApiException;
import org.springframework.context.SmartLifecycle;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The open SSE connections of this copy of the backend. */
@Component
class Streams implements SmartLifecycle {

	/** One connection: of an event's map, or (when {@code eventId} is null) of an account. */
	private record Client(SseEmitter emitter, Long eventId, Long accountId, String address) {
	}

	private final Set<Client> clients = ConcurrentHashMap.newKeySet();

	private final AtomicInteger open = new AtomicInteger();

	private final Map<String, Integer> openByAddress = new ConcurrentHashMap<>();

	private final RealtimeProperties properties;

	private volatile boolean running;

	Streams(RealtimeProperties properties) {
		this.properties = properties;
	}

	SseEmitter openForEvent(long eventId, String address) {
		return open(eventId, null, address);
	}

	SseEmitter openForAccount(long accountId, String address) {
		return open(null, accountId, address);
	}

	private SseEmitter open(Long eventId, Long accountId, String address) {
		if (openByAddress.merge(address, 1, Integer::sum) > properties.maxStreamsPerAddress()) {
			left(address);
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_STREAMS");
		}
		if (open.incrementAndGet() > properties.maxStreams()) {
			open.decrementAndGet();
			left(address);
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "TOO_MANY_STREAMS");
		}
		SseEmitter emitter = new SseEmitter(0L);
		Client client = new Client(emitter, eventId, accountId, address);
		Runnable forget = () -> forget(client);
		emitter.onCompletion(forget);
		emitter.onTimeout(forget);
		emitter.onError(error -> forget.run());
		// registered and told "ready" under one lock, so no change is delivered before "ready"
		synchronized (client) {
			clients.add(client);
			send(client, "ready", "{}");
		}
		return emitter;
	}

	void toEvent(long eventId, String name, String json) {
		clients.stream().filter(c -> c.eventId() != null && c.eventId() == eventId).forEach(c -> send(c, name, json));
	}

	void toAccount(long accountId, String name, String json) {
		clients.stream().filter(c -> c.accountId() != null && c.accountId() == accountId)
				.forEach(c -> send(c, name, json));
	}

	/** Also how a connection the browser closed is noticed: the write fails and the client is dropped. */
	@Scheduled(fixedDelayString = "${tikka.realtime.heartbeat:PT15S}")
	void ping() {
		clients.forEach(c -> send(c, "ping", "{}"));
	}

	private void send(Client client, String name, String json) {
		synchronized (client) {
			try {
				client.emitter().send(SseEmitter.event().name(name).data(json));
			}
			catch (IOException | RuntimeException e) {
				forget(client);
				client.emitter().completeWithError(e);
			}
		}
	}

	@Override
	public void start() {
		running = true;
	}

	/** Open streams never end by themselves: they are closed before the web server waits for its requests. */
	@Override
	public void stop() {
		running = false;
		clients.forEach(c -> c.emitter().complete());
	}

	@Override
	public boolean isRunning() {
		return running;
	}

	@Override
	public int getPhase() {
		return Integer.MAX_VALUE - 512; // stops before the web server's graceful shutdown (MAX_VALUE - 1024)
	}

	private void forget(Client client) {
		if (clients.remove(client)) {
			open.decrementAndGet();
			left(client.address());
		}
	}

	private void left(String address) {
		openByAddress.computeIfPresent(address, (key, count) -> count > 1 ? count - 1 : null);
	}

}
