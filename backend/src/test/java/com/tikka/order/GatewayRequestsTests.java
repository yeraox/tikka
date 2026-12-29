package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.tikka.PaymentApiTest;

/**
 * What we ask of the payment gateway, a boundary we do not own: charges and refunds. The simulated
 * gateway keeps working behind the spy. An order without an answer (silent card) expires after 6 s.
 */
@SpringBootTest(properties = { PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY,
		PaymentApiTest.NO_RECONCILIATION, "tikka.payment.response-timeout=PT6S",
		"tikka.payment.sweep-interval=PT0.5S" })
class GatewayRequestsTests extends PaymentApiTest {

	private static final String PRICE = "19.99";

	/** Three tickets at 19.99. */
	private static final String TOTAL_OF_THREE = "59.97";

	private static final int REQUEST_TIMEOUT_MILLIS = 5_000;

	/** How long we keep watching for a request that must not happen. */
	private static final int QUIET_MILLIS = 1_000;

	@MockitoSpyBean
	private PaymentGateway gateway;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		ana = newBuyer();
		bob = newBuyer();
	}

	// ---------------------------------------------------------------- charges

	@Test
	void payingForSeatsAsksForOneChargeOfTheExactTotal() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		long[] seats = fixtures.seats(zone, "A", 5);
		long event = fixtures.approvedEvent(venue, "Event " + System.nanoTime(), 30);
		fixtures.eventZone(event, zone, PRICE, 5);
		String reservation = reserved(ana, event, seatsBody(zone, seats[0], seats[1], seats[2]));

		String orderId = payAccepted(ana, reservation, APPROVED_CARD);

		awaitStatus(ana, orderId, "PAID");
		assertOnlyCharge(orderId, TOTAL_OF_THREE, APPROVED_CARD);
	}

	@Test
	void payingForGeneralPlacesAsksForOneChargeOfTheExactTotal() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Floor", "GENERAL");
		long event = fixtures.approvedEvent(venue, "Event " + System.nanoTime(), 30);
		fixtures.eventZone(event, zone, PRICE, 10);
		String reservation = reserved(ana, event, quantityBody(zone, 3));

		String orderId = payAccepted(ana, reservation, APPROVED_CARD);

		awaitStatus(ana, orderId, "PAID");
		assertOnlyCharge(orderId, TOTAL_OF_THREE, APPROVED_CARD);
	}

	@Test
	void payingSomeoneElsesReservationNeverAsksForACharge() {
		SeatedEvent show = seatedEvent(4);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(pay(bob, reservation, APPROVED_CARD)).hasStatus4xxClientError();

		verify(gateway, after(QUIET_MILLIS).never()).charge(any(), any(), any());
	}

	// ---------------------------------------------------------------- refunds

	@Test
	void aLateApprovalAsksForOneRefundOfThatOrder() {
		String orderId = expiredOrder();

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		awaitStatus(ana, orderId, "REFUNDED");
		assertOnlyRefund(orderId);
	}

	@Test
	void theSameLateApprovalDeliveredAgainDoesNotAskForASecondRefund() {
		String orderId = expiredOrder();
		String approval = webhookBody(newWebhookEventId(), orderId, "APPROVED");
		assertThat(webhook(approval)).hasStatusOk();
		verify(gateway, timeout(REQUEST_TIMEOUT_MILLIS)).refund(UUID.fromString(orderId));

		webhook(approval);

		assertOnlyRefund(orderId);
		awaitStatus(ana, orderId, "REFUNDED");
	}

	@Test
	void aLateApprovalRepeatedWithAnotherWebhookEventDoesNotAskForASecondRefund() {
		String orderId = expiredOrder();
		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();
		verify(gateway, timeout(REQUEST_TIMEOUT_MILLIS)).refund(UUID.fromString(orderId));

		webhook(orderId, "APPROVED");

		assertOnlyRefund(orderId);
		awaitStatus(ana, orderId, "REFUNDED");
	}

	@Test
	void anOrderApprovedInTimeNeverAsksForARefund() {
		buySeats(ana, seatedEvent(4), 0);

		verify(gateway, after(QUIET_MILLIS).never()).refund(any());
	}

	@Test
	void aLateDeclinedAnswerNeverAsksForARefund() {
		String orderId = expiredOrder();

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		verify(gateway, after(QUIET_MILLIS).never()).refund(any());
		awaitStatus(ana, orderId, "EXPIRED");
	}

	// ---------------------------------------------------------------- helpers

	/** Ana pays, the gateway never answers and the order expires. */
	private String expiredOrder() {
		SeatedEvent show = seatedEvent(4);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		awaitStatus(ana, orderId, "EXPIRED");
		return orderId;
	}

	private void assertOnlyCharge(String orderId, String amount, String cardNumber) {
		ArgumentCaptor<UUID> order = ArgumentCaptor.forClass(UUID.class);
		ArgumentCaptor<BigDecimal> charged = ArgumentCaptor.forClass(BigDecimal.class);
		ArgumentCaptor<String> card = ArgumentCaptor.forClass(String.class);
		verify(gateway, after(QUIET_MILLIS).times(1)).charge(any(), any(), any());
		verify(gateway).charge(order.capture(), charged.capture(), card.capture());
		assertThat(order.getValue()).hasToString(orderId);
		assertThat(charged.getValue()).isEqualByComparingTo(amount);
		assertThat(card.getValue()).isEqualTo(cardNumber);
	}

	/** One refund, for this order, and none for any other. */
	private void assertOnlyRefund(String orderId) {
		verify(gateway, after(QUIET_MILLIS).times(1)).refund(any());
		verify(gateway, times(1)).refund(UUID.fromString(orderId));
	}

}
