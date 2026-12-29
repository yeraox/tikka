package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Cases 143 and 144: the organizer cancels an approved event. It disappears with all its functions (143) and
 * everyone who paid gets the money back exactly once (144). The simulated gateway keeps working behind the spy. The
 * maximum wait for an answer is long, so an order that expires here does so because of the cancellation.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION, "tikka.payment.response-timeout=PT5M",
		"tikka.payment.sweep-interval=PT0.5S" })
class CancelledEventTests extends OrderApiTest {

	private static final String REASON = "The singer is ill";

	private static final Duration SETTLE = Duration.ofSeconds(20);

	/** How long things must stay as expected: longer than the gateway takes to answer. */
	private static final Duration QUIET = Duration.ofSeconds(1);

	@MockitoSpyBean
	private PaymentGateway gateway;

	private Instant fridayStart;

	private Instant saturdayStart;

	/** An event of someone else, in another venue. */
	private SeatedEvent other;

	/** The two functions of the event that is cancelled. Friday is the main one. Seats cost 50.00. */
	private SeatedEvent friday;

	private SeatedEvent saturday;

	private Buyer organizer;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		fridayStart = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		saturdayStart = fridayStart.plus(1, ChronoUnit.DAYS);
		other = seatedEvent(4);
		friday = seatedEventStartingAt("Summer nights", fridayStart, 6);
		saturday = new SeatedEvent(friday.venueId(), fixtures.functionOf(friday.eventId(), saturdayStart),
				friday.zoneId(), friday.seatIds());
		organizer = newAccountWithRole("ORGANIZER");
		owns(organizer, friday.eventId());
		owns(organizer, saturday.eventId());
		ana = newBuyer();
		bob = newBuyer();
	}

	// ---------------------------------------------------------------- the event disappears (case 143)

	// Case 143
	@Test
	void theOrganizerSeesTheEventCancelledWithItsReason() {
		assertThat(cancel(friday.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"status\": \"CANCELLED\", \"cancellationReason\": \"The singer is ill\"}");
	}

	// Case 143
	@Test
	void noFunctionOfACancelledEventCanBeOpened() {
		assertThat(publicEvent(friday.eventId())).hasStatusOk();
		assertThat(publicEvent(saturday.eventId())).hasStatusOk();

		cancelled(friday.eventId());

		assertThat(publicEvent(friday.eventId())).hasStatus(404);
		assertThat(publicEvent(saturday.eventId())).hasStatus(404);
	}

	// Case 143
	@Test
	void aCancelledEventLeavesTheCatalogAndTheOthersStay() {
		Instant tomorrow = Instant.now().plus(1, ChronoUnit.DAYS);
		fixtures.saleWindow(other.eventId(), tomorrow, tomorrow.plus(1, ChronoUnit.HOURS));
		assertThat(catalogIds()).contains(friday.eventId(), other.eventId());

		cancelled(friday.eventId());

		assertThat(catalogIds()).contains(other.eventId()).doesNotContain(friday.eventId(), saturday.eventId());
	}

	// Case 143
	@Test
	void noPurchaseSessionOpensInAnyFunctionOfACancelledEvent() {
		cancelled(friday.eventId());

		assertProblem(checkout(ana, friday.eventId()), 404, "EVENT_NOT_FOUND");
		assertProblem(checkout(ana, saturday.eventId()), 404, "EVENT_NOT_FOUND");
	}

	// Case 143
	@Test
	void payingALiveReservationOfACancelledEventIsNotFoundAndNothingIsCharged() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));
		cancelled(friday.eventId());

		assertProblem(pay(ana, reservation, APPROVED_CARD), 404, "EVENT_NOT_FOUND");

		staysTrue(() -> assertThat(chargedOrders()).isEmpty());
		assertThat(ticketCodes(ana)).isEmpty();
	}

	// Case 143
	@Test
	void whoCouldNotPayForACancelledEventCanReserveInAnother() {
		String reservation = reserved(ana, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(0)));
		cancelled(friday.eventId());
		assertProblem(pay(ana, reservation, APPROVED_CARD), 404, "EVENT_NOT_FOUND");

		assertThat(reserve(ana, other.eventId(), seatsBody(other.zoneId(), other.seat(0)))).hasStatus(201);
	}

	// ---------------------------------------------------------------- when it can be cancelled (case 143)

	// Case 143
	@Test
	void anEventCanBeCancelledBeforeItsSaleOpens() {
		SeatedEvent upcoming = seatedEventWithSaleOpeningAt(4, Instant.now().plus(3, ChronoUnit.DAYS));
		owns(organizer, upcoming.eventId());

		assertThat(cancel(upcoming.eventId())).hasStatusOk();
	}

	// Case 143
	@Test
	void anEventCanBeCancelledAfterItsSaleCloses() {
		saleIsOver(friday.eventId());
		saleIsOver(saturday.eventId());

		assertThat(cancel(friday.eventId())).hasStatusOk();
	}

	// ---------------------------------------------------------------- refused (case 143)

	static Stream<String> invalidBodies() {
		return Stream.of("{}", "{\"reason\": null}", "{\"reason\": \"\"}", "{\"reason\": \"   \"}",
				cancelBody("x".repeat(501)));
	}

	// Case 143
	@ParameterizedTest
	@MethodSource("invalidBodies")
	void withoutAValidReasonNothingIsCancelled(String body) {
		assertThat(mvc.perform(cancelRequest(organizer, friday.eventId(), body))).hasStatus(400);

		assertThat(publicEvent(friday.eventId())).hasStatusOk();
	}

	// Case 143
	@Test
	void aReasonOfFiveHundredCharactersIsAccepted() {
		String longest = "x".repeat(500);

		MvcTestResult result = mvc.perform(cancelRequest(organizer, friday.eventId(), cancelBody(longest)));

		assertThat(result).hasStatusOk();
		assertThat(text(result, "$.cancellationReason")).isEqualTo(longest);
	}

	// Case 143
	@Test
	void anotherOrganizersEventIsNotFoundAndStaysOnSale() {
		Buyer stranger = newAccountWithRole("ORGANIZER");

		assertProblem(cancel(stranger, friday.eventId()), 404, "EVENT_NOT_FOUND");

		assertThat(publicEvent(friday.eventId())).hasStatusOk();
	}

	// Case 143
	@Test
	void aBuyerCannotCancelAnEvent() {
		assertThat(cancel(ana, friday.eventId())).hasStatus(403);

		assertThat(publicEvent(friday.eventId())).hasStatusOk();
	}

	// Case 143
	@ParameterizedTest
	@ValueSource(strings = { "DRAFT", "IN_REVIEW", "REJECTED" })
	void anEventThatIsNotApprovedCannotBeCancelled(String status) {
		long event = fixtures.event(friday.venueId(), "Not approved", status, Instant.now().plus(60, ChronoUnit.DAYS),
				Instant.now().plus(20, ChronoUnit.DAYS));
		owns(organizer, event);

		assertProblem(cancel(event), 409, "INVALID_STATE");
	}

	// Case 143
	@Test
	void anEventWhoseFirstFunctionHasStartedCannotBeCancelledAndNobodyIsRefunded() {
		String orderId = buySeats(ana, saturday, 0);
		saleIsOver(friday.eventId());
		saleIsOver(saturday.eventId());
		jdbc.update("UPDATE event SET starts_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS)), friday.eventId());

		assertProblem(cancel(friday.eventId()), 409, "EVENT_STARTED");

		staysTrue(() -> assertThat(refundedOrders()).isEmpty());
		assertThat(orderStatus(ana, orderId)).isEqualTo("PAID");
	}

	// ---------------------------------------------------------------- refunds (case 144)

	// Case 144
	@Test
	void everyPaidOrderOfEveryFunctionIsRefundedOnce() {
		String anas = buySeats(ana, friday, 0, 1);
		String bobs = buySeats(bob, saturday, 0);

		cancelled(friday.eventId());

		awaitOrder(ana, anas, "REFUNDED");
		awaitOrder(bob, bobs, "REFUNDED");
		assertOnlyRefunds(anas, bobs);
	}

	// Case 144
	@Test
	void theTicketsOfACancelledEventVanish() {
		String orderId = buySeats(ana, friday, 0, 1);
		assertThat(ticketCodes(ana)).hasSize(2);

		cancelled(friday.eventId());

		awaitOrder(ana, orderId, "REFUNDED");
		assertThat(ticketCodes(ana)).isEmpty();
	}

	// Case 144
	@Test
	void aFailedOrderIsNeverRefunded() {
		String paid = buySeats(ana, friday, 0);
		String reservation = reserved(bob, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(1)));
		String failed = payAccepted(bob, reservation, DECLINED_CARD);
		awaitStatus(bob, failed, "FAILED");

		cancelled(friday.eventId());

		awaitOrder(ana, paid, "REFUNDED");
		assertOnlyRefunds(paid);
		assertThat(orderStatus(bob, failed)).isEqualTo("FAILED");
	}

	// Case 144
	@Test
	void theOrdersOfOtherEventsAreUntouched() {
		String kept = buySeats(bob, other, 0);
		String refunded = buySeats(ana, friday, 0);

		cancelled(friday.eventId());

		awaitOrder(ana, refunded, "REFUNDED");
		assertOnlyRefunds(refunded);
		assertThat(orderStatus(bob, kept)).isEqualTo("PAID");
		assertThat(ticketCodes(bob)).hasSize(1);
	}

	// Cases 143 and 144
	@Test
	void cancellingAgainIsRefusedAndDoesNotRefundAgain() {
		String orderId = buySeats(ana, friday, 0);
		cancelled(friday.eventId());
		awaitOrder(ana, orderId, "REFUNDED");

		assertProblem(cancel(friday.eventId()), 409, "INVALID_STATE");

		assertOnlyRefunds(orderId);
	}

	// Case 144
	@Test
	void fiveCancellationsAtOnceCancelOnceAndRefundOnce() {
		String anas = buySeats(ana, friday, 0);
		String bobs = buySeats(bob, saturday, 0);
		List<MockMvcRequestBuilder> requests = Stream
				.generate(() -> cancelRequest(organizer, friday.eventId(), cancelBody(REASON))).limit(5).toList();

		List<MvcTestResult> results = performSimultaneously(requests);

		assertThat(count(results, 200)).isEqualTo(1);
		assertThat(count(results, 409)).isEqualTo(4);
		awaitOrder(ana, anas, "REFUNDED");
		awaitOrder(bob, bobs, "REFUNDED");
		assertOnlyRefunds(anas, bobs);
	}

	// ---------------------------------------------------------------- orders still being paid (case 144)

	// Case 144
	@Test
	void anOrderStillBeingPaidExpiresWithoutRefund() {
		String orderId = unansweredOrder();

		cancelled(friday.eventId());

		awaitOrder(ana, orderId, "EXPIRED");
		assertOnlyRefunds();
	}

	// Case 144
	@Test
	void ifTheUnansweredPaymentIsApprovedAfterTheCancellationItIsRefundedOnce() {
		String orderId = unansweredOrder();
		cancelled(friday.eventId());
		awaitOrder(ana, orderId, "EXPIRED");

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		awaitOrder(ana, orderId, "REFUNDED");
		assertOnlyRefunds(orderId);
		assertThat(ticketCodes(ana)).isEmpty();
	}

	// Case 144
	@Test
	void ifTheUnansweredPaymentIsDeclinedAfterTheCancellationThereIsNoRefund() {
		String orderId = unansweredOrder();
		cancelled(friday.eventId());
		awaitOrder(ana, orderId, "EXPIRED");

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();

		assertOnlyRefunds();
		assertThat(orderStatus(ana, orderId)).isEqualTo("EXPIRED");
	}

	// ---------------------------------------------------------------- what the buyer sees (case 144)

	// Case 144
	@Test
	void theBuyerSeesWhatWasCancelledAndWhy() {
		String orderId = buySeats(ana, saturday, 0, 1);
		cancelled(friday.eventId());
		awaitOrder(ana, orderId, "REFUNDED");

		MvcTestResult refunds = refunds(ana);

		assertThat(refunds).hasStatusOk();
		assertThat(texts(refunds, "$[*].orderId")).containsExactly(orderId);
		assertThat(texts(refunds, "$[*].eventName")).containsExactly("Summer nights");
		assertThat(Instant.parse(text(refunds, "$[0].startsAt"))).isEqualTo(saturdayStart);
		assertThat(number(refunds, "$[0].quantity")).isEqualTo(2);
		assertThat(text(refunds, "$[0].amount")).isEqualTo("100.00");
		assertThat(text(refunds, "$[0].reason")).isEqualTo("The singer is ill");
	}

	// Case 144
	@Test
	void eachBuyerSeesOnlyTheirOwnRefunds() {
		String anas = buySeats(ana, friday, 0);
		String bobs = buySeats(bob, friday, 1);
		cancelled(friday.eventId());
		awaitOrder(ana, anas, "REFUNDED");
		awaitOrder(bob, bobs, "REFUNDED");

		assertThat(texts(refunds(ana), "$[*].orderId")).containsExactly(anas);
		assertThat(texts(refunds(bob), "$[*].orderId")).containsExactly(bobs);
	}

	// Case 144
	@Test
	void aBuyerWithNothingRefundedSeesAnEmptyList() {
		buySeats(ana, friday, 0);

		assertThat(refunds(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	// Case 144
	@Test
	void anOrderRefundedForAnotherReasonAppearsWithoutReason() {
		String orderId = buySeats(ana, friday, 0);
		fixtures.refund(orderId);

		MvcTestResult refunds = refunds(ana);

		assertThat(refunds).hasStatusOk();
		assertThat(texts(refunds, "$[*].orderId")).containsExactly(orderId);
		assertThat(texts(refunds, "$[*].reason")).isEqualTo(Collections.singletonList(null));
	}

	// ---------------------------------------------------------------- paying and cancelling at once (case 144)

	// Cases 143 and 144
	@RepeatedTest(10)
	void payingWhileTheEventIsCancelledNeverLeavesAPaidOrderNorAChargeWithoutItsRefund() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));

		List<MvcTestResult> results = performSimultaneously(List.of(payRequest(ana, reservation, APPROVED_CARD),
				cancelRequest(organizer, friday.eventId(), cancelBody(REASON))));

		MvcTestResult payment = results.getFirst();
		assertThat(results.getLast()).hasStatusOk();
		if (payment.getResponse().getStatus() != 202) {
			assertProblem(payment, 404, "EVENT_NOT_FOUND");
		}
		staysTrue(() -> {
			if (payment.getResponse().getStatus() == 202) {
				assertThat(orderStatus(ana, text(payment, "$.id"))).isNotIn("PAID", "PENDING");
			}
			// This card is always approved: every charge that was asked for has its refund, and only one.
			List<String> charged = chargedOrders();
			assertThat(charged).hasSizeLessThanOrEqualTo(1);
			assertThat(refundedOrders()).isEqualTo(charged);
			charged.forEach(id -> assertThat(orderStatus(ana, id)).isEqualTo("REFUNDED"));
			assertThat(ticketCodes(ana)).isEmpty();
		});
	}

	// Case 144
	@RepeatedTest(10)
	void anApprovalArrivingWhileTheEventIsCancelledEndsRefundedOnce() {
		String orderId = unansweredOrder();

		List<MvcTestResult> results = performSimultaneously(List.of(
				signedWebhookRequest(webhookBody(newWebhookEventId(), orderId, "APPROVED")),
				cancelRequest(organizer, friday.eventId(), cancelBody(REASON))));

		assertThat(results.getLast()).hasStatusOk();
		awaitOrder(ana, orderId, "REFUNDED");
		assertOnlyRefunds(orderId);
		assertThat(ticketCodes(ana)).isEmpty();
	}

	// ---------------------------------------------------------------- helpers

	private void owns(Buyer account, long eventId) {
		fixtures.organizedBy(eventId, fixtures.accountId(account.email()));
	}

	private static String cancelBody(String reason) {
		return "{\"reason\": \"%s\"}".formatted(reason);
	}

	private MockMvcRequestBuilder cancelRequest(Buyer who, long eventId, String body) {
		return as(who, mvc.post().uri("/api/organizer/events/{id}/cancel", eventId))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private MvcTestResult cancel(Buyer who, long eventId) {
		return mvc.perform(cancelRequest(who, eventId, cancelBody(REASON)));
	}

	private MvcTestResult cancel(long eventId) {
		return cancel(organizer, eventId);
	}

	private void cancelled(long eventId) {
		assertThat(cancel(eventId)).hasStatusOk();
	}

	private MvcTestResult publicEvent(long eventId) {
		return mvc.perform(mvc.get().uri("/api/events/{id}", eventId));
	}

	private List<Long> catalogIds() {
		return longs(mvc.perform(mvc.get().uri("/api/events")), "$[*].id");
	}

	private MvcTestResult refunds(Buyer buyer) {
		return mvc.perform(as(buyer, mvc.get().uri("/api/orders/refunds")));
	}

	/** Ana pays for a Friday seat and the gateway never answers by itself. */
	private String unansweredOrder() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));
		return payAccepted(ana, reservation, SILENT_CARD);
	}

	/** Unlike {@code awaitStatus}, PAID and EXPIRED are steps on the way here, not a failure. */
	private void awaitOrder(Buyer buyer, String orderId, String status) {
		Awaitility.await().atMost(SETTLE).pollInterval(Duration.ofMillis(150))
				.untilAsserted(() -> assertThat(orderStatus(buyer, orderId)).isEqualTo(status));
	}

	/** Waits (up to 20 s) until it is true and stays so for a while. */
	private static void staysTrue(Runnable assertion) {
		Awaitility.await().during(QUIET).atMost(SETTLE).pollInterval(Duration.ofMillis(100))
				.untilAsserted(assertion::run);
	}

	private void assertOnlyRefunds(String... orderIds) {
		staysTrue(() -> assertThat(refundedOrders()).containsExactlyInAnyOrder(orderIds));
	}

	/** The order of every refund asked of the gateway, repeated if it was asked twice. */
	private List<String> refundedOrders() {
		return ordersAskedTo("refund");
	}

	private List<String> chargedOrders() {
		return ordersAskedTo("charge");
	}

	private List<String> ordersAskedTo(String request) {
		return Mockito.mockingDetails(gateway).getInvocations().stream()
				.filter(call -> call.getMethod().getName().equals(request))
				.map(call -> call.getArgument(0).toString()).toList();
	}

}
