package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Cases 21 to 24: the gateway's answer. Orders are paid with the silent card, so the gateway
 * never answers by itself and each test sends the answer it wants.
 */
class PaymentWebhookTests extends OrderApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	private String reservation;

	private String orderId;

	@BeforeEach
	void arrange() {
		show = seatedEvent(8);
		ana = newBuyer();
		bob = newBuyer();
		reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		orderId = payAccepted(ana, reservation, SILENT_CARD);
	}

	private void assertNothingChanged() {
		assertThat(orderStatus(ana, orderId)).isEqualTo("PENDING");
		assertThat(ticketCodes(ana)).isEmpty();
		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("PAYING");
	}

	// ---------------------------------------------------------------- the answer is processed

	@Test
	void anApprovedAnswerIsOkAndTheOrderIsPaid() {
		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	@Test
	void anApprovedAnswerCreatesOneTicketPerSeat() {
		webhook(orderId, "APPROVED");

		assertThat(ticketCodes(ana)).hasSize(2);
		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(2);
	}

	@Test
	void anApprovedAnswerSellsTheSeatsAndRemovesTheReservation() {
		webhook(orderId, "APPROVED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "SOLD");
		assertReservationGone(ana, reservation);
	}

	@Test
	void aDeclinedAnswerFailsTheOrderAndGivesTheReservationBack() {
		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("FAILED");
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("HELD");
	}

	@Test
	void theGatewayNeedsNeitherASessionNorACsrfTokenOnlyTheSignature() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertThat(mvc.perform(webhookRequest(body, sign(body, WEBHOOK_SECRET)))).hasStatusOk();
	}

	@Test
	void theSignatureIsOverTheExactBytesOfTheBody() {
		String body = "{ \"eventId\" :  \"%s\",\n \"orderId\": \"%s\" ,\"outcome\":\"APPROVED\" }\n"
				.formatted(newWebhookEventId(), orderId);

		assertThat(webhook(body)).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	@Test
	void anAnswerFromTheGatewayForAGeneralOrderSellsItsPlaces() {
		GeneralEvent party = generalEvent(10);
		String general = reserved(bob, party.eventId(), quantityBody(party.zoneId(), 3));
		String generalOrder = payAccepted(bob, general, SILENT_CARD);

		webhook(generalOrder, "APPROVED");

		assertThat(orderStatus(bob, generalOrder)).isEqualTo("PAID");
		assertThat(ticketCodes(bob)).hasSize(3);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
	}

	// ---------------------------------------------------------------- signature (case 21)

	@Test
	void anAnswerWithoutSignatureIsUnauthorized() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertProblem(mvc.perform(webhookRequest(body, null)), 401, "INVALID_SIGNATURE");
	}

	@Test
	void anAnswerWithoutSignatureChangesNothing() {
		mvc.perform(webhookRequest(webhookBody(newWebhookEventId(), orderId, "APPROVED"), null));

		assertNothingChanged();
	}

	@Test
	void anAnswerWithAWrongSignatureIsUnauthorized() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertProblem(mvc.perform(webhookRequest(body, "00".repeat(32))), 401, "INVALID_SIGNATURE");
		assertNothingChanged();
	}

	@Test
	void anAnswerSignedWithAnotherSecretIsUnauthorized() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertProblem(mvc.perform(webhookRequest(body, sign(body, "another-secret"))), 401, "INVALID_SIGNATURE");
		assertNothingChanged();
	}

	@Test
	void aSignatureOfAnotherBodyIsUnauthorized() {
		String signedBody = webhookBody(newWebhookEventId(), orderId, "DECLINED");
		String sentBody = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertProblem(mvc.perform(webhookRequest(sentBody, sign(signedBody, WEBHOOK_SECRET))),
				401, "INVALID_SIGNATURE");
		assertNothingChanged();
	}

	@Test
	void aBlankSignatureIsUnauthorized() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertProblem(mvc.perform(webhookRequest(body, "")), 401, "INVALID_SIGNATURE");
	}

	@Test
	void theSignatureIsCheckedBeforeLookingForTheOrder() {
		String body = webhookBody(newWebhookEventId(), UUID.randomUUID().toString(), "APPROVED");

		assertProblem(mvc.perform(webhookRequest(body, null)), 401, "INVALID_SIGNATURE");
	}

	@Test
	void theSignatureIsCheckedBeforeTheBodyIsValidated() {
		assertProblem(mvc.perform(webhookRequest("{}", null)), 401, "INVALID_SIGNATURE");
	}

	@Test
	void aRejectedSignatureDoesNotUseUpTheEventId() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");
		mvc.perform(webhookRequest(body, "00".repeat(32)));

		assertThat(webhook(body)).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	// ---------------------------------------------------------------- repeated and late answers (cases 22 and 23)

	@Test
	void theSameAnswerSentTwiceIsOkBothTimes() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertThat(webhook(body)).hasStatusOk();
		assertThat(webhook(body)).hasStatusOk();
	}

	@Test
	void theSameAnswerSentTwiceDoesNotDuplicateTheTickets() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		webhook(body);
		webhook(body);

		assertThat(ticketCodes(ana)).hasSize(2);
		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(2);
	}

	@Test
	void theSameAnswerSentManyTimesAtTheSameInstantCreatesTheTicketsOnce() {
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");
		List<MockMvcRequestBuilder> requests = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			requests.add(signedWebhookRequest(body));
		}

		List<MvcTestResult> results = performSimultaneously(requests);

		assertThat(count(results, 200)).isEqualTo(8);
		assertThat(ticketCodes(ana)).hasSize(2);
		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	@Test
	void theSameEventIdWithAnotherOutcomeIsIgnored() {
		String eventId = newWebhookEventId();
		webhook(webhookBody(eventId, orderId, "APPROVED"));

		assertThat(webhook(webhookBody(eventId, orderId, "DECLINED"))).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
		assertThat(ticketCodes(ana)).hasSize(2);
	}

	@Test
	void theSameEventIdForAnotherOrderIsOkAndChangesNothing() {
		String bobReservation = reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(4)));
		String bobOrder = payAccepted(bob, bobReservation, SILENT_CARD);
		String eventId = newWebhookEventId();
		webhook(webhookBody(eventId, orderId, "APPROVED"));

		assertThat(webhook(webhookBody(eventId, bobOrder, "APPROVED"))).hasStatusOk();

		assertThat(orderStatus(bob, bobOrder)).isEqualTo("PENDING");
		assertThat(ticketCodes(bob)).isEmpty();
	}

	@Test
	void aDeclinedAnswerOnAPaidOrderIsIgnored() {
		webhook(orderId, "APPROVED");

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
		assertThat(ticketCodes(ana)).hasSize(2);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD");
	}

	@Test
	void anotherApprovedAnswerWithAnotherEventIdOnAPaidOrderDoesNotDuplicateTheTickets() {
		webhook(orderId, "APPROVED");

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertThat(ticketCodes(ana)).hasSize(2);
		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	@Test
	void anApprovedAnswerOnAFailedOrderIsOkAndChangesNothing() {
		webhook(orderId, "DECLINED");

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("FAILED");
		assertThat(ticketCodes(ana)).isEmpty();
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("HELD");
	}

	@Test
	void aDeclinedAnswerOnAFailedOrderIsOkAndDoesNotFailTheRetry() {
		webhook(orderId, "DECLINED");
		String retry = payAccepted(ana, reservation, SILENT_CARD);

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		assertThat(orderStatus(ana, retry)).isEqualTo("PENDING");
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("PAYING");
	}

	@Test
	void aSecondDeclinedAnswerForTheRetryReleasesTheSeats() {
		webhook(orderId, "DECLINED");
		String retry = payAccepted(ana, reservation, SILENT_CARD);

		assertThat(webhook(retry, "DECLINED")).hasStatusOk();

		assertThat(orderStatus(ana, retry)).isEqualTo("FAILED");
		assertReservationGone(ana, reservation);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// ---------------------------------------------------------------- unknown order and invalid body (case 24)

	@Test
	void anAnswerForAnOrderThatDoesNotExistIsNotFound() {
		MvcTestResult result = webhook(UUID.randomUUID().toString(), "APPROVED");

		assertProblem(result, 404, "ORDER_NOT_FOUND");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"eventId\": \"evt_x\", \"orderId\": \"%s\"}",
			"{\"eventId\": \"evt_x\", \"orderId\": \"%s\", \"outcome\": \"MAYBE\"}",
			"{\"eventId\": \"evt_x\", \"orderId\": \"%s\", \"outcome\": null}",
			"{\"orderId\": \"%s\", \"outcome\": \"APPROVED\"}",
			"{\"eventId\": \"\", \"orderId\": \"%s\", \"outcome\": \"APPROVED\"}",
			"{\"eventId\": \"evt_x\", \"outcome\": \"APPROVED\"}" })
	void anAnswerWithAnInvalidBodyIsABadRequestAndChangesNothing(String template) {
		String body = template.contains("%s") ? template.formatted(orderId) : template;

		assertProblem(webhook(body), 400, "VALIDATION_ERROR");
		assertNothingChanged();
	}

	@Test
	void anAnswerThatIsNotJsonIsABadRequest() {
		assertThat(webhook("this is not json")).hasStatus(400);
		assertNothingChanged();
	}

	@Test
	void anInvalidAnswerDoesNotUseUpTheEventId() {
		String eventId = newWebhookEventId();
		webhook("{\"eventId\": \"%s\", \"orderId\": \"%s\", \"outcome\": \"MAYBE\"}".formatted(eventId, orderId));

		assertThat(webhook(webhookBody(eventId, orderId, "APPROVED"))).hasStatusOk();

		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

}
