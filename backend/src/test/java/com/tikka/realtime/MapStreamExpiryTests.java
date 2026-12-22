package com.tikka.realtime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;

/** Case 5: a reservation that expires and is swept announces its seats as free. Reservations last 2 s; the sweep runs every 0.5 s. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.reservation.duration=PT2S", "tikka.reservation.sweep-interval=PT0.5S" })
class MapStreamExpiryTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
	}

	@Test
	void anExpiredReservationAnnouncesItsSeatsAsFreeWithoutAnyoneDoingAnything() {
		SseClient map = mapOf(show.eventId());
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0), show.seat(1));

		expectSeats(map, show.zoneId(), "FREE", show.seat(0), show.seat(1));
		map.expectNothing();
	}

	@Test
	void aReservationOfPlacesThatExpiresAnnouncesNoneHeld() {
		GeneralEvent party = generalEvent(10);
		SseClient map = mapOf(party.eventId());
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		expectPlaces(map, party.zoneId(), 3, 0);

		expectPlaces(map, party.zoneId(), 0, 0);
		map.expectNothing();
	}

	@Test
	void anExtendedReservationDoesNotExpireAtItsOriginalTime() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient map = mapOf(show.eventId());
		extend(ana, reservation);

		Thread.sleep(3500);

		map.expectNothing();
	}

	@Test
	void aReleasedReservationDoesNotAnnounceItsExpiryLater() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient map = mapOf(show.eventId());
		release(ana, reservation);
		expectSeats(map, show.zoneId(), "FREE", show.seat(0));

		Thread.sleep(3500);

		map.expectNothing();
	}

}
