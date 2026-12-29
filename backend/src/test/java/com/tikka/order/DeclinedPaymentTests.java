package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 13 to 16: a card the gateway declines. The first rejection allows one retry; the next ones do not. */
class DeclinedPaymentTests extends OrderApiTest {

	private static final String OTHER_APPROVED_CARD = "5555555555554444";

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(8);
		ana = newBuyer();
		bob = newBuyer();
	}

	/** Reserves seats 0 and 1, pays with the declined card and waits for the order to fail. */
	private String declinedReservation(Buyer buyer) {
		String reservation = reserved(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		awaitStatus(buyer, payAccepted(buyer, reservation, DECLINED_CARD), "FAILED");
		return reservation;
	}

	// ---------------------------------------------------------------- first rejection (case 13)

	@Test
	void theFirstRejectionMakesTheOrderFailed() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, DECLINED_CARD);

		MvcTestResult settled = awaitStatus(ana, orderId, "FAILED");

		assertThat(number(settled, "$.attempt")).isEqualTo(1);
		assertThat(texts(settled, "$.tickets[*].code")).isEmpty();
	}

	@Test
	void theFirstRejectionGivesTheReservationBackAsHeldWithTheSameSeats() {
		String reservation = declinedReservation(ana);

		MvcTestResult viewed = view(ana, reservation);

		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(longs(viewed, "$.seatIds")).containsExactlyInAnyOrder(show.seat(0), show.seat(1));
		assertThat(number(viewed, "$.quantity")).isEqualTo(2);
	}

	@Test
	void afterTheFirstRejectionTheReservationHasAnExpiryAgainOfAtLeastTheMinimumTime() {
		String reservation = declinedReservation(ana);

		MvcTestResult viewed = view(ana, reservation);

		assertThat(isNullAt(viewed, "$.expiresAt")).isFalse();
		assertThat(expiresAt(viewed)).isAfter(Instant.now().plus(Duration.ofSeconds(100)));
	}

	@Test
	void afterTheFirstRejectionTheReservationKeepsTheTimeItHadWhenPayingIfItIsMoreThanTheMinimum() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		Instant originalExpiry = expiresAt(created);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		Instant newExpiry = expiresAt(view(ana, reservation));

		assertThat(Duration.between(originalExpiry, newExpiry).abs()).isLessThan(Duration.ofSeconds(20));
	}

	@Test
	void afterTheFirstRejectionTheSeatsAreStillHeldForOthers() {
		declinedReservation(ana);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactlyInAnyOrder(show.seat(0), show.seat(1));
		assertProblem(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 409, "SEATS_UNAVAILABLE");
	}

	@Test
	void afterTheFirstRejectionThereAreNoTickets() {
		declinedReservation(ana);

		assertThat(ticketCodes(ana)).isEmpty();
	}

	// ---------------------------------------------------------------- retry (case 14)

	@Test
	void afterTheFirstRejectionPayingWithAnotherCardIsAttemptTwo() {
		String reservation = declinedReservation(ana);

		MvcTestResult retry = pay(ana, reservation, OTHER_APPROVED_CARD);

		assertThat(retry).hasStatus(202);
		assertThat(number(retry, "$.attempt")).isEqualTo(2);
		assertThat(text(retry, "$.status")).isEqualTo("PENDING");
		assertThat(text(retry, "$.cardLast4")).isEqualTo("4444");
	}

	@Test
	void theRetryWithAnotherCardIsCompleted() {
		String reservation = declinedReservation(ana);
		String retry = payAccepted(ana, reservation, OTHER_APPROVED_CARD);

		MvcTestResult settled = awaitStatus(ana, retry, "PAID");

		assertThat(texts(settled, "$.tickets[*].code")).hasSize(2);
		assertThat(ticketCodes(ana)).hasSize(2);
		assertReservationGone(ana, reservation);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "SOLD");
	}

	@Test
	void theFirstOrderStaysFailedAfterTheRetryIsPaid() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String first = payAccepted(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, first, "FAILED");
		awaitStatus(ana, payAccepted(ana, reservation, OTHER_APPROVED_CARD), "PAID");

		assertThat(orderStatus(ana, first)).isEqualTo("FAILED");
	}

	@Test
	void aFailedOrderDoesNotCountAgainstTheAccountLimitOfTheRetry() {
		String reservation = reserved(ana, show.eventId(),
				seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2), show.seat(3)));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		MvcTestResult retry = pay(ana, reservation, OTHER_APPROVED_CARD);

		assertThat(retry).hasStatus(202);
		awaitStatus(ana, text(retry, "$.id"), "PAID");
		assertThat(ticketCodes(ana)).hasSize(4);
	}

	@Test
	void aRejectionOfOneBuyerDoesNotCostAnotherBuyerTheirRetry() {
		declinedReservation(ana);
		String reservation = reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(4), show.seat(5)));

		awaitStatus(bob, payAccepted(bob, reservation, DECLINED_CARD), "FAILED");

		// bob is on his own first rejection: his reservation is held again
		MvcTestResult viewed = view(bob, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
	}

	// ---------------------------------------------------------------- second rejection (case 15)

	@Test
	void theSecondRejectionMakesTheSecondOrderFailedToo() {
		String reservation = declinedReservation(ana);
		String second = payAccepted(ana, reservation, DECLINED_CARD);

		MvcTestResult settled = awaitStatus(ana, second, "FAILED");

		assertThat(number(settled, "$.attempt")).isEqualTo(2);
	}

	@Test
	void theSecondRejectionReleasesTheReservation() {
		String reservation = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertReservationGone(ana, reservation);
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void theSecondRejectionLeavesTheSeatsFree() {
		String reservation = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
	}

	@Test
	void afterTheSecondRejectionAnotherBuyerCanReserveTheSeats() {
		String reservation = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)))).hasStatus(201);
	}

	@Test
	void theSecondRejectionOfAGeneralReservationGivesTheirPlacesBack() {
		GeneralEvent party = generalEvent(10);
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	@Test
	void payingAgainWithTheSameDeclinedCardAfterTheFirstRejectionIsAlsoAttemptTwo() {
		String reservation = declinedReservation(ana);

		MvcTestResult again = pay(ana, reservation, DECLINED_CARD);

		assertThat(again).hasStatus(202);
		assertThat(number(again, "$.attempt")).isEqualTo(2);
	}

	// ---------------------------------------------------------------- after a double rejection (case 16)

	@Test
	void afterADoubleRejectionTheAccountCanReserveAgain() {
		String reservation = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)))).hasStatus(201);
	}

	@Test
	void afterADoubleRejectionAFailedOrderDoesNotUseUpTheAccountLimit() {
		String reservation = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2),
				show.seat(3)))).hasStatus(201);
	}

	@Test
	void aSingleRejectionAfterADoubleRejectionReleasesTheSeatsAgainWithoutRetry() {
		String first = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, first, DECLINED_CARD), "FAILED");
		String again = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		String order = payAccepted(ana, again, DECLINED_CARD);

		MvcTestResult settled = awaitStatus(ana, order, "FAILED");
		assertThat(number(settled, "$.attempt")).isEqualTo(3);
		assertReservationGone(ana, again);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
	}

	@Test
	void everyFurtherRejectionKeepsReleasingTheSeats() {
		String first = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, first, DECLINED_CARD), "FAILED");
		for (int round = 0; round < 2; round++) {
			String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
			awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

			assertReservationGone(ana, reservation);
		}
	}

	@Test
	void afterADoubleRejectionAnApprovedCardPaysTheNewReservationNormally() {
		String first = declinedReservation(ana);
		awaitStatus(ana, payAccepted(ana, first, DECLINED_CARD), "FAILED");
		String again = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(2)));

		MvcTestResult paid = pay(ana, again, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(number(paid, "$.attempt")).isEqualTo(3);
		awaitStatus(ana, text(paid, "$.id"), "PAID");
		assertThat(ticketCodes(ana)).hasSize(1);
	}

	@Test
	void theRetryIsPerEventSoADoubleRejectionInOneEventDoesNotAffectAnother() {
		String first = declinedReservation(ana);
		// The second rejection gives the seats back, so the account can reserve in another event.
		awaitStatus(ana, payAccepted(ana, first, DECLINED_CARD), "FAILED");
		saleIsOver(show.eventId());
		assertReservationGone(ana, first);
		SeatedEvent other = seatedEvent(3);
		saleIsOpen(other.eventId());
		String reservation = reserved(ana, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));

		MvcTestResult paid = pay(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, text(paid, "$.id"), "FAILED");

		assertThat(number(paid, "$.attempt")).isEqualTo(1);
		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
	}

}
