package com.tikka.booking;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.tikka.ApiException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The reservation store: Redis scripts that check and change everything at once. Each script runs
 * atomically, so no other request sees a half-made reservation.
 */
@Component
class RedisReservations implements HoldsRestorer {

	/** What a script answers: a status word and the rest of its values. */
	record Answer(String status, List<Object> values) {

		boolean ok() {
			return "OK".equals(status);
		}

		String text(int index) {
			return String.valueOf(values.get(index));
		}

	}

	private static final String LOADED_KEY = "loaded";

	private final StringRedisTemplate redis;

	private final ObjectProvider<StateRecovery> recovery;

	private final Object loadLock = new Object();

	private final String prelude;

	private final Map<String, DefaultRedisScript<List>> scripts = new ConcurrentHashMap<>();

	RedisReservations(StringRedisTemplate redis, ObjectProvider<StateRecovery> recovery) {
		this.redis = redis;
		this.recovery = recovery;
		this.prelude = read("prelude");
	}

	Answer reserve(String reservationId, long account, long event, long zone, boolean seated, int quantity,
			int limit, int bought, int capacity, Duration duration, List<Long> seatIds) {
		List<String> args = new ArrayList<>(List.of(reservationId, String.valueOf(account), String.valueOf(event),
				String.valueOf(zone), seated ? "SEATED" : "GENERAL", String.valueOf(quantity), String.valueOf(limit),
				String.valueOf(bought), String.valueOf(capacity), String.valueOf(duration.toMillis())));
		seatIds.forEach(id -> args.add(String.valueOf(id)));
		ensureLoaded();
		return answer(run("reserve", args));
	}

	/** Opens or answers the purchase session: OK, end (ms), extension flag. */
	Answer checkout(long account, long event, Duration duration) {
		return answer(run("checkout", List.of(String.valueOf(account), String.valueOf(event),
				String.valueOf(duration.toMillis()))));
	}

	/** Ends the purchase session, unless the account holds a reservation in the event. */
	void leave(long account, long event) {
		run("leave", List.of(String.valueOf(account), String.valueOf(event)));
	}

	Answer extend(String reservationId, long account, Duration extension) {
		return answer(run("extend", List.of(reservationId, String.valueOf(account), String.valueOf(extension.toMillis()))));
	}

	Answer release(String reservationId, long account) {
		return answer(run("release", List.of(reservationId, String.valueOf(account))));
	}

	Answer view(String reservationId, long account) {
		return answer(run("view", List.of(reservationId, String.valueOf(account))));
	}

	Answer freeze(String reservationId, long account) {
		return answer(run("freeze", List.of(reservationId, String.valueOf(account))));
	}

	void thaw(String reservationId, Duration minimum) {
		run("thaw", List.of(reservationId, String.valueOf(minimum.toMillis())));
	}

	void cancel(String reservationId) {
		run("cancel", List.of(reservationId));
	}

	List<String> payingFor(Duration age) {
		return run("paying", List.of(String.valueOf(age.toMillis()))).stream().map(String::valueOf).toList();
	}

	@Override
	public void restoreSold(String reservationId, String orderId, long eventId, long zoneId, List<Long> seatIds,
			int quantity) {
		run("sell", List.of(reservationId, orderId, String.valueOf(eventId), String.valueOf(zoneId),
				String.valueOf(quantity), csv(seatIds)));
	}

	@Override
	public void restorePending(String reservationId, long accountId, long eventId, long zoneId, List<Long> seatIds,
			int quantity) {
		run("restore-pending", List.of(reservationId, String.valueOf(accountId), String.valueOf(eventId),
				String.valueOf(zoneId), String.valueOf(quantity), csv(seatIds)));
	}

	/** Free places become sold to an order, all or none. */
	Answer take(String orderId, long event, long zone, boolean seated, int quantity, int capacity, List<Long> seatIds) {
		ensureLoaded();
		return answer(run("take", List.of(orderId, String.valueOf(event), String.valueOf(zone), seated ? "SEATED" : "GENERAL",
				String.valueOf(quantity), String.valueOf(capacity), csv(seatIds))));
	}

	/** The places sold to an order become free. */
	void giveBack(String orderId, long event, long zone, int quantity, List<Long> seatIds) {
		run("give-back", List.of(orderId, String.valueOf(event), String.valueOf(zone), String.valueOf(quantity), csv(seatIds)));
	}

	void markLoaded() {
		guard(() -> {
			redis.opsForValue().set(LOADED_KEY, "1");
			return null;
		});
	}

	/**
	 * With Redis empty (a restart, or it lost its data) nothing may be reserved until what PostgreSQL has
	 * sold or is charging is back in Redis.
	 */
	private void ensureLoaded() {
		if (isLoaded()) {
			return;
		}
		synchronized (loadLock) {
			if (!isLoaded()) {
				recovery.orderedStream().forEach(r -> r.restore(this));
				markLoaded();
			}
		}
	}

	private boolean isLoaded() {
		return Boolean.TRUE.equals(guard(() -> redis.hasKey(LOADED_KEY)));
	}

	private static String csv(List<Long> ids) {
		return ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
	}

	private static <T> T guard(java.util.function.Supplier<T> call) {
		try {
			return call.get();
		}
		catch (DataAccessResourceFailureException | QueryTimeoutException e) {
			throw unavailable(e);
		}
	}

	List<Answer> mine(long account) {
		return run("mine", List.of(String.valueOf(account))).stream().map(item -> answer(asList(item))).toList();
	}

	/** Held seat ids, sold seat ids, places held and places sold in a general zone. */
	record ZoneState(List<Long> heldSeats, List<Long> soldSeats, int heldPlaces, int soldPlaces) {
	}

	ZoneState zoneState(long event, long zone) {
		ensureLoaded();
		List<Object> state = run("zone-state", List.of(String.valueOf(event), String.valueOf(zone)));
		return new ZoneState(ids(state.get(0)), ids(state.get(1)), Integer.parseInt(String.valueOf(state.get(2))),
				Integer.parseInt(String.valueOf(state.get(3))));
	}

	/** Returns the number of expired reservations released. */
	long sweep(int batch) {
		return Long.parseLong(String.valueOf(run("sweep", List.of(String.valueOf(batch))).get(0)));
	}

	/** {@code true} while the account is within its limit; otherwise the milliseconds until it may try again. */
	long millisUntilAllowed(long account, int limitPerMinute) {
		List<Object> result = run("rate", List.of(String.valueOf(account), String.valueOf(limitPerMinute)));
		return "1".equals(String.valueOf(result.get(0))) ? 0 : Long.parseLong(String.valueOf(result.get(1)));
	}

	private static Answer answer(List<Object> raw) {
		return new Answer(String.valueOf(raw.get(0)), raw.subList(1, raw.size()));
	}

	@SuppressWarnings("unchecked")
	private static List<Object> asList(Object value) {
		return (List<Object>) value;
	}

	private static List<Long> ids(Object value) {
		return asList(value).stream().map(item -> Long.parseLong(String.valueOf(item))).toList();
	}

	@SuppressWarnings("unchecked")
	private List<Object> run(String name, List<String> args) {
		DefaultRedisScript<List> script = scripts.computeIfAbsent(name, key -> {
			DefaultRedisScript<List> created = new DefaultRedisScript<>(prelude + "\n" + read(key), List.class);
			return created;
		});
		try {
			return (List<Object>) redis.execute(script, List.of(), args.toArray());
		}
		catch (DataAccessResourceFailureException | QueryTimeoutException e) {
			throw unavailable(e);
		}
	}

	static ApiException unavailable(Exception cause) {
		return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RESERVATIONS_UNAVAILABLE");
	}

	private static String read(String name) {
		try (var in = new ClassPathResource("redis/" + name + ".lua").getInputStream()) {
			return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
