package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;

/** Case 25: an order the gateway never answers expires after 3 s; a late approval is refunded. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.payment.response-timeout=PT3S", "tikka.payment.sweep-interval=PT0.5S" })
class MyStreamUnansweredOrderTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
	}

	@Test
	void anOrderWithoutAnswerNotifiesExpiredWithNoRetry() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		expectOrder(mine, orderId, "EXPIRED", false);
		mine.expectNothing();
	}

	@Test
	void aLateApprovalNotifiesRefunded() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		expectOrder(mine, orderId, "EXPIRED", false);

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		expectOrder(mine, orderId, "REFUNDED", false);
		mine.expectNothing();
	}

	@Test
	void aLateDeclineNotifiesNothing() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		expectOrder(mine, orderId, "EXPIRED", false);

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		mine.expectNothing();
	}

	@Test
	void aRepeatedLateApprovalNotifiesRefundedOnlyOnce() {
		SseClient mine = streamOf(ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		expectOrder(mine, orderId, "EXPIRED", false);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		webhook(body);
		webhook(body);

		expectOrder(mine, orderId, "REFUNDED", false);
		mine.expectNothing();
	}

}
