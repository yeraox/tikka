package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;

/**
 * Case 6: nobody sweeps (the sweep runs once an hour), so an expired reservation is only noticed
 * when someone else reserves its seat: then FREE arrives, and after it HELD. Reservations last 2 s.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.reservation.duration=PT2S", "tikka.reservation.sweep-interval=PT1H" })
class MapStreamLazyExpiryTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
		bob = newBuyer();
	}

	@Test
	void reservingAnExpiredSeatAnnouncesFreeAndThenHeld() {
		SseClient map = mapOf(show.eventId());
		var created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		waitUntilAfter(expiresAt(created), Duration.ofMillis(700));
		map.expectNothing(); // nobody has swept: the expiry has not been noticed yet

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);

		expectSeats(map, show.zoneId(), "FREE", show.seat(0));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		map.expectNothing();
	}

	@Test
	void reservingPlacesThatFreedByExpiryAnnouncesFreeAndThenHeld() {
		GeneralEvent party = generalEvent(5);
		SseClient map = mapOf(party.eventId());
		var created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 4));
		expectPlaces(map, party.zoneId(), 4, 0);
		waitUntilAfter(expiresAt(created), Duration.ofMillis(700));
		map.expectNothing();

		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 2))).hasStatus(201);

		expectPlaces(map, party.zoneId(), 0, 0);
		expectPlaces(map, party.zoneId(), 2, 0);
		map.expectNothing();
	}

}
