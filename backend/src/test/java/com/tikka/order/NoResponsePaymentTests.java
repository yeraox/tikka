package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Cases 17 to 20: the gateway never answers (silent card). Reservations last 2 s, the maximum
 * wait is 6 s. "Not yet" is checked well before 6 s and "already" by polling after it.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION, "tikka.reservation.duration=PT2S", "tikka.payment.response-timeout=PT6S",
		"tikka.payment.sweep-interval=PT0.5S" })
class NoResponsePaymentTests extends OrderApiTest {

	private static final Duration CLEARLY_EXPIRED = Duration.ofMillis(700);

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
		bob = newBuyer();
	}

	// ---------------------------------------------------------------- while waiting (case 17)

	@Test
	void aReservationInPaymentIsStillPayingAfterItsDurationHasPassed() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("PAYING");
		assertThat(isNullAt(viewed, "$.expiresAt")).isTrue();
		assertThat(orderStatus(ana, orderId)).isEqualTo("PENDING");
	}

	@Test
	void theSeatsOfAReservationInPaymentStayHeldAfterItsDurationHasPassed() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, idOfCreated(created), SILENT_CARD);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
		assertProblem(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 409, "SEATS_UNAVAILABLE");
	}

	@Test
	void thePlacesOfAGeneralReservationInPaymentStayTakenAfterItsDurationHasPassed() {
		GeneralEvent party = generalEvent(3);
		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		payAccepted(ana, idOfCreated(created), SILENT_CARD);

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isZero();
		assertProblem(reserve(bob, party.eventId(), quantityBody(party.zoneId(), 1)), 409, "ZONE_FULL");
	}

	@Test
	void payingAReservationThatAlreadyExpiredIsNotFound() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertProblem(pay(ana, idOfCreated(created), APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- the maximum wait (case 18)

	@Test
	void aPaymentWithoutAnswerExpiresTheOrder() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		MvcTestResult settled = awaitStatus(ana, orderId, "EXPIRED");

		assertThat(texts(settled, "$.tickets[*].code")).isEmpty();
		assertThat(ticketCodes(ana)).isEmpty();
	}

	@Test
	void whenTheOrderExpiresTheReservationDisappears() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		awaitStatus(ana, payAccepted(ana, reservation, SILENT_CARD), "EXPIRED");

		assertReservationGone(ana, reservation);
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void whenTheOrderExpiresTheSeatsAreFreeAndAnotherBuyerCanReserveThem() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		awaitStatus(ana, payAccepted(ana, reservation, SILENT_CARD), "EXPIRED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)))).hasStatus(201);
	}

	@Test
	void whenTheOrderExpiresThePlacesOfAGeneralZoneAreAvailableAgain() {
		GeneralEvent party = generalEvent(3);
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		awaitStatus(ana, payAccepted(ana, reservation, SILENT_CARD), "EXPIRED");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(3);
	}

	@Test
	void anExpiredOrderDoesNotCountAgainstTheAccountLimit() {
		String reservation = reserved(ana, show.eventId(),
				seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2), show.seat(3)));
		awaitStatus(ana, payAccepted(ana, reservation, SILENT_CARD), "EXPIRED");

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1), show.seat(2),
				show.seat(3)))).hasStatus(201);
	}

	// ---------------------------------------------------------------- a late answer (cases 19 and 20)

	@Test
	void anApprovedAnswerThatArrivesLateIsOkAndTheOrderIsRefunded() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("REFUNDED");
	}

	@Test
	void aRefundedOrderHasNoTickets() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");

		webhook(orderId, "APPROVED");

		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).isEmpty();
		assertThat(ticketCodes(ana)).isEmpty();
	}

	@Test
	void aLateApprovalDoesNotSellTheSeatsNorTakeThemFromTheFreePool() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");

		webhook(orderId, "APPROVED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	@Test
	void aLateApprovalDoesNotTouchTheSaleOfTheSameSeatsToSomeoneElse() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");
		String bobOrder = buySeats(bob, show, 0);

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("REFUNDED");
		assertThat(orderStatus(bob, bobOrder)).isEqualTo("PAID");
		assertThat(ticketCodes(bob)).hasSize(1);
		assertThat(ticketCodes(ana)).isEmpty();
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD");
	}

	@Test
	void theSameLateApprovalSentTwiceIsOkBothTimesAndStaysRefunded() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertThat(webhook(body)).hasStatusOk();
		assertThat(webhook(body)).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("REFUNDED");
	}

	@Test
	void aDeclinedAnswerThatArrivesLateIsOkAndChangesNothing() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("EXPIRED");
		assertThat(ticketCodes(ana)).isEmpty();
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	@Test
	void aLateDeclinedAnswerDoesNotBringTheReservationBack() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");

		webhook(orderId, "DECLINED");

		assertReservationGone(ana, reservation);
	}

}
