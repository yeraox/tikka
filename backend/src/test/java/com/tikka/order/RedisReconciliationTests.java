package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Case 30: the periodic task refills Redis from PostgreSQL. Redis is emptied and nobody reserves
 * anything: after the interval (1 s) the sold or pending places show up on their own.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		"tikka.reconciliation.interval=PT1S" })
class RedisReconciliationTests extends OrderApiTest {

	private static final Duration TIMEOUT = Duration.ofSeconds(20);

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		party = generalEvent(10);
		ana = newBuyer();
	}

	@Test
	void afterRedisIsEmptiedTheSoldSeatsAreSoldAgainWithoutAnyoneReserving() {
		buySeats(ana, show, 0, 1);
		emptyRedis();

		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
						.containsEntry(show.seat(1), "SOLD").containsEntry(show.seat(2), "FREE"));
	}

	@Test
	void afterRedisIsEmptiedTheSoldGeneralPlacesAreTakenAgainWithoutAnyoneReserving() {
		buyPlaces(ana, party, 3);
		emptyRedis();

		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7));
	}

	@Test
	void afterRedisIsEmptiedThePlacesOfAPendingOrderAreTakenAgainWithoutAnyoneReserving() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();

		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7));
	}

	// ---------------------------------------------------------------- the task is idempotent

	@Test
	void severalReconciliationCyclesDoNotTakeMorePlacesOfAGeneralZoneThanWereSold() throws InterruptedException {
		buyPlaces(ana, party, 3);

		Thread.sleep(5000); // at least four cycles of one second

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
	}

	@Test
	void severalReconciliationCyclesAfterEmptyingRedisStillCountEachSoldPlaceOnce() throws InterruptedException {
		buyPlaces(ana, party, 3);
		emptyRedis();
		Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(300)).untilAsserted(
				() -> assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7));

		Thread.sleep(5000);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
	}

	@Test
	void severalReconciliationCyclesLeaveTheSeatsOfANumberedZoneAsTheyWere() throws InterruptedException {
		buySeats(ana, show, 0, 1);

		Thread.sleep(5000);

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "SOLD").containsEntry(show.seat(2), "FREE")
				.containsEntry(show.seat(3), "FREE");
		assertThat(availablePlaces(show.eventId(), show.zoneId())).isEqualTo(2);
	}

	@Test
	void severalReconciliationCyclesDoNotReleaseTheSeatsOfAReservationBeingHeld() throws InterruptedException {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		Thread.sleep(3000);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

}
