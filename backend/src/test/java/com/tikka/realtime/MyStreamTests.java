package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/** Cases 19 to 20, 22 to 24, 26 to 28: the personal stream of an account. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION })
class MyStreamTests extends RealtimeApiTest {

	private static final String OTHER_APPROVED_CARD = "5555555555554444";

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(6);
		ana = newBuyer();
		bob = newBuyer();
	}

	private String reserveSeat(Buyer buyer, int position) {
		return reserved(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(position)));
	}

	// ---------------------------------------------------------------- case 19: access

	@Test
	void withoutASessionItIsUnauthorized() {
		SseClient client = connect(port, "/api/me/stream", null);

		assertThat(client.status()).isEqualTo(401);
	}

	@Test
	void withASessionThatDoesNotExistItIsUnauthorized() {
		SseClient client = connect(port, "/api/me/stream", "not-a-real-session");

		assertThat(client.status()).isEqualTo(401);
	}

	@Test
	void afterLoggingOutTheOldSessionIsUnauthorized() {
		assertThat(mvc.perform(as(ana, mvc.post().uri("/api/auth/logout")))).hasStatusOk();

		SseClient client = connect(port, "/api/me/stream", ana.session().getValue());

		assertThat(client.status()).isEqualTo(401);
	}

	// ---------------------------------------------------------------- case 20: opening

	@Test
	void withASessionItOpensAsAnEventStream() {
		SseClient client = connect(port, "/api/me/stream", ana.session().getValue());

		assertThat(client.status()).isEqualTo(200);
		assertThat(client.contentType()).startsWith("text/event-stream");
	}

	@Test
	void theFirstEventOfThePersonalStreamIsReadyWithAnEmptyObject() {
		SseClient client = connect(port, "/api/me/stream", ana.session().getValue());

		Event first = client.next();

		assertThat(first.name()).isEqualTo("ready");
		assertThat(first.data()).isEqualToIgnoringWhitespace("{}");
	}

	@Test
	void theMapAndMyReservationsDoNotShowUpInThePersonalStream() {
		SseClient mine = streamOf(ana);

		reserveSeat(ana, 0);
		reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		mine.expectNothing();
	}

	// ---------------------------------------------------------------- case 22: releasing

	@Test
	void releasingMyOwnReservationDoesNotNotifyMe() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);

		assertThat(release(ana, reservation)).hasStatus(204);

		mine.expectNothing();
	}

	// ---------------------------------------------------------------- case 23: paid

	@Test
	void anApprovedPaymentNotifiesThatTheOrderIsPaidWithNoRetry() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);

		String orderId = payAndSettle(ana, reservation);

		expectOrder(mine, orderId, "PAID", false);
		mine.expectNothing();
	}

	@Test
	void startingToPayDoesNotNotifyBecauseThePendingOrderIsNotACompletedChange() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);

		payAccepted(ana, reservation, SILENT_CARD);

		mine.expectNothing();
	}

	@Test
	void aPaidOrderForPlacesAlsoNotifies() {
		GeneralEvent party = generalEvent(10);
		SseClient mine = streamOf(ana);

		String orderId = buyPlaces(ana, party.eventId(), party.zoneId(), 2);

		expectOrder(mine, orderId, "PAID", false);
	}

	// ---------------------------------------------------------------- case 24: rejected

	@Test
	void theFirstRejectionNotifiesFailedWithRetryAndTheSecondWithoutIt() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);

		String first = payAccepted(ana, reservation, DECLINED_CARD);
		expectOrder(mine, first, "FAILED", true);

		String second = payAccepted(ana, reservation, DECLINED_CARD);
		expectOrder(mine, second, "FAILED", false);
		mine.expectNothing();
	}

	@Test
	void afterTheFirstRejectionARetryThatSucceedsNotifiesPaid() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		expectOrder(mine, payAccepted(ana, reservation, DECLINED_CARD), "FAILED", true);

		String retry = payAccepted(ana, reservation, OTHER_APPROVED_CARD);

		expectOrder(mine, retry, "PAID", false);
	}

	@Test
	void aSingleRejectionOnAnAccountThatAlreadyUsedItsRetryIsNotRetryable() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		expectOrder(mine, payAccepted(ana, reservation, DECLINED_CARD), "FAILED", true);
		expectOrder(mine, payAccepted(ana, reservation, DECLINED_CARD), "FAILED", false);
		String again = reserveSeat(ana, 1);

		String rejected = payAccepted(ana, again, DECLINED_CARD);

		expectOrder(mine, rejected, "FAILED", false);
	}

	// ---------------------------------------------------------------- case 26: repeated webhook

	@Test
	void theSameWebhookRepeatedNotifiesOnlyOnce() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		assertThat(webhook(body)).hasStatusOk();
		assertThat(webhook(body)).hasStatusOk();

		expectOrder(mine, orderId, "PAID", false);
		mine.expectNothing();
	}

	@Test
	void anotherApprovalForAnAlreadyPaidOrderNotifiesNothing() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();
		expectOrder(mine, orderId, "PAID", false);

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		mine.expectNothing();
	}

	@Test
	void aDeclinedAnswerForAnAlreadyPaidOrderNotifiesNothing() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();
		expectOrder(mine, orderId, "PAID", false);

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		mine.expectNothing();
	}

	@Test
	void theSameDeclinedWebhookRepeatedNotifiesOnlyOnce() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "DECLINED");

		webhook(body);
		webhook(body);

		expectOrder(mine, orderId, "FAILED", true);
		mine.expectNothing();
	}

	@Test
	void aWebhookWithABadSignatureNotifiesNothing() {
		SseClient mine = streamOf(ana);
		String reservation = reserveSeat(ana, 0);
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		var rejected = mvc.perform(mvc.post().uri("/api/webhooks/payments")
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body)
				.header("X-Signature", sign(body, "wrong-secret")));

		assertThat(rejected).hasStatus(401);
		mine.expectNothing();
	}

	// ---------------------------------------------------------------- case 27: several tabs

	@Test
	void twoTabsOfTheSameAccountBothReceiveTheNotice() {
		SseClient firstTab = streamOf(ana);
		SseClient secondTab = streamOf(ana);
		String reservation = reserveSeat(ana, 0);

		String orderId = payAndSettle(ana, reservation);

		expectOrder(firstTab, orderId, "PAID", false);
		expectOrder(secondTab, orderId, "PAID", false);
		firstTab.expectNothing();
		secondTab.expectNothing();
	}

	@Test
	void aTabOpenedWithAnotherSessionOfTheSameAccountAlsoReceivesIt() {
		Buyer anaOnTheOtherDevice = loginAgain(ana);
		SseClient here = streamOf(ana);
		SseClient there = streamOf(anaOnTheOtherDevice);
		String reservation = reserveSeat(ana, 0);

		String orderId = payAndSettle(ana, reservation);

		expectOrder(here, orderId, "PAID", false);
		expectOrder(there, orderId, "PAID", false);
	}

	// ---------------------------------------------------------------- case 28: other accounts

	@Test
	void anotherAccountDoesNotReceiveMyNotices() {
		SseClient hers = streamOf(ana);
		SseClient his = streamOf(bob);
		String reservation = reserveSeat(ana, 0);

		String orderId = payAndSettle(ana, reservation);

		expectOrder(hers, orderId, "PAID", false);
		his.expectNothing();
	}

	@Test
	void eachAccountReceivesOnlyItsOwnOrders() {
		SseClient hers = streamOf(ana);
		SseClient his = streamOf(bob);
		String anaOrder = payAndSettle(ana, reserveSeat(ana, 0));
		String bobOrder = payAndSettle(bob, reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(1))));

		expectOrder(hers, anaOrder, "PAID", false);
		expectOrder(his, bobOrder, "PAID", false);
		hers.expectNothing();
		his.expectNothing();
	}

	private Buyer loginAgain(Buyer buyer) {
		String credentials = "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(buyer.email(), PASSWORD);
		var cookie = mvc.perform(withCsrf(mvc.post().uri("/api/auth/login"))
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(credentials)).getResponse()
				.getCookie("SESSION");
		assertThat(cookie).isNotNull();
		return new Buyer(buyer.email(), cookie);
	}

}
