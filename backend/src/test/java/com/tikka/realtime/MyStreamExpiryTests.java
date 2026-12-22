package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/** Cases 21 and 22: my reservation expires (they last 2 s here) and I am told; releasing it myself tells me nothing. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.reservation.duration=PT2S", "tikka.reservation.sweep-interval=PT0.5S" })
class MyStreamExpiryTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
		bob = newBuyer();
	}

	private static void assertExpired(Event event, String reservationId, long eventId) {
		assertThat(event.name()).isEqualTo("reservation-expired");
		assertThat(event.text("$.reservationId")).isEqualTo(reservationId);
		assertThat(event.number("$.eventId")).isEqualTo(eventId);
	}

	@Test
	void anExpiredReservationNotifiesItsReservationIdAndEventId() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertExpired(mine.next(), reservation, show.eventId());
		mine.expectNothing();
	}

	@Test
	void anExpiredReservationOfPlacesNotifiesToo() {
		GeneralEvent party = generalEvent(10);
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));

		assertExpired(mine.next(), reservation, party.eventId());
	}

	@Test
	void eachExpiredReservationOfMineNotifiesWithItsOwnIds() {
		SeatedEvent other = seatedEvent(3);
		SseClient mine = streamOf(ana);
		String first = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String second = reserved(ana, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));

		Event one = mine.next();
		Event two = mine.next();

		var byReservation = java.util.Map.of(one.text("$.reservationId"), one, two.text("$.reservationId"), two);
		assertExpired(byReservation.get(first), first, show.eventId());
		assertExpired(byReservation.get(second), second, other.eventId());
	}

	@Test
	void theExpiryOfAnotherAccountsReservationDoesNotNotifyMe() {
		SseClient mine = streamOf(ana);
		SseClient his = streamOf(bob);
		String reservation = reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertExpired(his.next(), reservation, show.eventId());
		mine.expectNothing();
	}

	@Test
	void everyOpenTabReceivesTheExpiry() {
		SseClient firstTab = streamOf(ana);
		SseClient secondTab = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertExpired(firstTab.next(), reservation, show.eventId());
		assertExpired(secondTab.next(), reservation, show.eventId());
	}

	@Test
	void releasingTheReservationMyselfNeverNotifiesNotEvenWhenItsTimeWouldHavePassed() throws InterruptedException {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(release(ana, reservation)).hasStatus(204);

		mine.expectNothing(Duration.ofSeconds(4));
	}

	@Test
	void aReservationThatIsBeingPaidDoesNotNotifyAnExpiry() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, reservation, SILENT_CARD);

		mine.expectNothing(Duration.ofSeconds(4));
	}

	@Test
	void aPaidReservationDoesNotNotifyAnExpiryLater() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, cardOf(ana));
		expectOrder(mine, orderId, "PAID", false);

		mine.expectNothing(Duration.ofSeconds(4));
	}

}
