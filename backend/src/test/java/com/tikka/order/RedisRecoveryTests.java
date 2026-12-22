package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Cases 28 and 29: Redis is emptied (it is only used to provoke the failure; the result is read
 * through the API). Redis also holds the sessions, so buyers log in again afterwards. The
 * periodic reconciliation is off (once an hour): what is checked is the rebuild that every
 * reservation attempt triggers.
 */
class RedisRecoveryTests extends OrderApiTest {

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		party = generalEvent(4);
		ana = newBuyer();
	}

	// ---------------------------------------------------------------- after a sale (case 28)

	@Test
	void afterRedisIsEmptiedASoldSeatCannotBeReserved() {
		buySeats(ana, show, 0);
		emptyRedis();

		MvcTestResult attempt = reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(attempt, 409, "SEATS_UNAVAILABLE");
		assertThat(longs(attempt, "$.unavailableSeatIds")).containsExactly(show.seat(0));
	}

	@Test
	void afterRedisIsEmptiedAndAReservationIsAttemptedSoldSeatsAreStillListedAsSold() {
		buySeats(ana, show, 0, 1);
		emptyRedis();
		reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "SOLD").containsEntry(show.seat(2), "FREE")
				.containsEntry(show.seat(3), "FREE");
	}

	@Test
	void afterRedisIsEmptiedTheSeatsThatWereNotSoldCanStillBeReserved() {
		buySeats(ana, show, 0);
		emptyRedis();

		assertThat(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(1)))).hasStatus(201);
	}

	@Test
	void afterRedisIsEmptiedASoldSeatIsNotCountedAsAvailable() {
		buySeats(ana, show, 0, 1);
		emptyRedis();
		reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(2)));

		assertThat(availablePlaces(show.eventId(), show.zoneId())).isEqualTo(1);
	}

	@Test
	void afterRedisIsEmptiedSoldGeneralPlacesAreStillTaken() {
		buyPlaces(ana, party, 3);
		emptyRedis();
		Buyer bob = newBuyer();

		assertProblem(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 2)), 409, "ZONE_FULL");
		assertThat(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1))).hasStatus(201);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isZero();
	}

	@Test
	void afterRedisIsEmptiedTheTicketsAreStillThereOnceTheBuyerLogsInAgain() {
		buySeats(ana, show, 0, 1);
		emptyRedis();

		assertThat(ticketCodes(login(ana))).hasSize(2);
	}

	@Test
	void afterRedisIsEmptiedAPaidOrderIsStillPaid() {
		String orderId = buySeats(ana, show, 0);
		emptyRedis();

		assertThat(orderStatus(login(ana), orderId)).isEqualTo("PAID");
	}

	// ---------------------------------------------------------------- with a pending order (case 29)

	@Test
	void afterRedisIsEmptiedTheSeatsOfAPendingOrderCannotBeReserved() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();

		MvcTestResult attempt = reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		assertProblem(attempt, 409, "SEATS_UNAVAILABLE");
	}

	@Test
	void afterRedisIsEmptiedTheSeatsOfAPendingOrderAreStillHeldForTheList() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();
		reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "HELD")
				.containsEntry(show.seat(1), "HELD").containsEntry(show.seat(2), "FREE");
	}

	@Test
	void afterRedisIsEmptiedThePlacesOfAPendingGeneralOrderAreStillTaken() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();

		assertProblem(reserve(newBuyer(), party.eventId(), quantityBody(party.zoneId(), 2)), 409, "ZONE_FULL");
	}

	@Test
	void afterRedisIsEmptiedAPendingOrderIsStillPending() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		emptyRedis();

		assertThat(orderStatus(login(ana), orderId)).isEqualTo("PENDING");
	}

	@Test
	void afterRedisIsEmptiedASeatOfAFailedOrderCanBeReservedAgain() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, orderId, "FAILED");
		String retry = payAccepted(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, retry, "FAILED");
		emptyRedis();

		assertThat(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

}
