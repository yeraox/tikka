package com.tikka.realtime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;

/** Case 9: an order the gateway never answers expires after 3 s and its seats are announced as free. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.payment.response-timeout=PT3S", "tikka.payment.sweep-interval=PT0.5S" })
class MapStreamUnansweredOrderTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
	}

	@Test
	void anOrderWithoutAnswerThatExpiresAnnouncesItsSeatsAsFree() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0), show.seat(1));

		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		expectSeats(map, show.zoneId(), "FREE", show.seat(0), show.seat(1));
		awaitStatus(ana, orderId, "EXPIRED");
		map.expectNothing();
	}

	@Test
	void aLateApprovalAfterTheExpiryAnnouncesNothingMore() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		expectSeats(map, show.zoneId(), "FREE", show.seat(0));

		webhook(orderId, "APPROVED"); // refunded: the seats were already given back

		awaitStatus(ana, orderId, "REFUNDED");
		map.expectNothing();
	}

	@Test
	void aPlacesOrderWithoutAnswerThatExpiresAnnouncesNoneHeld() {
		GeneralEvent party = generalEvent(10);
		SseClient map = mapOf(party.eventId());
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 4));
		expectPlaces(map, party.zoneId(), 4, 0);

		payAccepted(ana, reservation, SILENT_CARD);

		expectPlaces(map, party.zoneId(), 0, 0);
	}

}
