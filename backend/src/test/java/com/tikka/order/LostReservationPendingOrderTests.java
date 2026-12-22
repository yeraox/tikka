package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Case 29 to the end: Redis loses the reservation of a pending order (it is emptied). Once the
 * periodic task has refilled it, the places stay taken; when the order times out (6 s) it
 * expires and the places are free and reservable again.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		"tikka.reconciliation.interval=PT1S", "tikka.payment.response-timeout=PT6S",
		"tikka.payment.sweep-interval=PT0.5S" })
class LostReservationPendingOrderTests extends OrderApiTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(20);

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		party = generalEvent(3);
		ana = newBuyer();
	}

	@Test
	void afterReconciliationTheSeatsOfAPendingOrderWhoseReservationWasLostCannotBeReserved() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();
		Thread.sleep(2500);

		assertProblem(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(1))),
				409, "SEATS_UNAVAILABLE");
	}

	@Test
	void whenThePendingOrderWhoseReservationWasLostExpiresItsSeatsAreFreeAndReservable() throws InterruptedException {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();
		Thread.sleep(2500);
		Buyer bob = newBuyer();
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(1)))).hasStatus(409);
		Buyer back = login(ana);

		awaitStatus(back, orderId, "EXPIRED");

		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
						.containsEntry(show.seat(1), "FREE"));
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)))).hasStatus(201);
	}

	@Test
	void thePlacesOfAPendingGeneralOrderWhoseReservationWasLostAreTakenUntilItExpiresAndFreeAfterwards()
			throws InterruptedException {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();
		Thread.sleep(2500);
		Buyer bob = newBuyer();
		assertProblem(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1)), 409, "ZONE_FULL");
		Buyer back = login(ana);

		awaitStatus(back, orderId, "EXPIRED");

		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(3));
		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 3))).hasStatus(201);
	}

}
