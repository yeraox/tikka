package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 130 and 131: each function (date) of an event has its own seats and places, but an account
 * buys once in the whole event and the limit per card counts all its functions together.
 */
class PurchaseAcrossFunctionsTests extends OrderApiTest {

	private static final String ALREADY_PURCHASED = "ALREADY_PURCHASED_IN_EVENT";

	/** Two functions of one event with stalls (6 seats) and floor (20 places). The limit per person is 4. */
	private SeatedEvent friday;

	private SeatedEvent saturday;

	private GeneralEvent fridayFloor;

	private GeneralEvent saturdayFloor;

	private Buyer ana;

	private Buyer bob;

	private long anaId;

	@BeforeEach
	void arrange() {
		friday = seatedEvent(6);
		long floor = fixtures.zone(friday.venueId(), "Floor", "GENERAL");
		fixtures.eventZone(friday.eventId(), floor, "30.00", 20);
		fixtures.purchaseLimit(friday.eventId(), 4);
		saturday = anotherFunction(31);
		fridayFloor = new GeneralEvent(friday.venueId(), friday.eventId(), floor, 20);
		saturdayFloor = new GeneralEvent(friday.venueId(), saturday.eventId(), floor, 20);
		ana = newBuyer();
		bob = newBuyer();
		anaId = fixtures.accountId(ana.email());
	}

	private SeatedEvent anotherFunction(long daysFromNow) {
		long id = fixtures.functionOf(friday.eventId(), Instant.now().plus(daysFromNow, ChronoUnit.DAYS));
		return new SeatedEvent(friday.venueId(), id, friday.zoneId(), friday.seatIds());
	}

	private void assertSessionOpens(MvcTestResult opened) {
		assertThat(opened.getResponse().getStatus()).isBetween(200, 299);
	}

	private void assertNothingRemains(long eventId, int bought) {
		assertThat(purchaseStatus(ana, eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo(
				"{\"purchaseLimit\": 4, \"bought\": %d, \"remaining\": 0}".formatted(bought));
	}

	private void assertTheWholeLimitRemains(long eventId) {
		assertThat(purchaseStatus(ana, eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo(
				"{\"purchaseLimit\": 4, \"bought\": 0, \"held\": 0, \"remaining\": 4}");
	}

	// ---------------------------------------------------------------- each function has its own seats

	// Case 130
	@Test
	void aSeatBoughtInOneFunctionStaysFreeInTheOther() {
		buySeats(ana, friday, 0);

		assertThat(seatStatuses(friday.eventId(), friday.zoneId())).containsEntry(friday.seat(0), "SOLD");
		assertThat(seatStatuses(saturday.eventId(), saturday.zoneId())).containsEntry(saturday.seat(0), "FREE");
	}

	// Case 130
	@Test
	void aSeatHeldInOneFunctionStaysFreeInTheOther() {
		reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));

		assertThat(heldSeats(friday.eventId(), friday.zoneId())).containsExactly(friday.seat(0));
		assertThat(heldSeats(saturday.eventId(), saturday.zoneId())).isEmpty();
	}

	// Case 130
	@Test
	void placesBoughtInOneFunctionStayAvailableInTheOther() {
		buyPlaces(ana, fridayFloor, 3);

		assertThat(availablePlaces(friday.eventId(), fridayFloor.zoneId())).isEqualTo(17);
		assertThat(availablePlaces(saturday.eventId(), saturdayFloor.zoneId())).isEqualTo(20);
	}

	// Case 130
	@Test
	void twoBuyersCanBuyTheSameSeatInTwoFunctions() {
		buySeats(ana, friday, 0);
		buySeats(bob, saturday, 0);

		assertThat(longs(tickets(ana), "$[*].eventId")).containsExactly(friday.eventId());
		assertThat(longs(tickets(ana), "$[*].number")).containsExactly(1L);
		assertThat(longs(tickets(bob), "$[*].eventId")).containsExactly(saturday.eventId());
		assertThat(longs(tickets(bob), "$[*].number")).containsExactly(1L);
		assertThat(seatStatuses(saturday.eventId(), saturday.zoneId())).containsEntry(saturday.seat(0), "SOLD");
	}

	// ---------------------------------------------------------------- one purchase in the whole event

	// Case 131
	@Test
	void whoeverBoughtInTheFirstFunctionCannotOpenAPurchaseSessionForTheOther() {
		buySeats(ana, friday, 0, 1);

		assertProblem(checkout(ana, saturday.eventId()), 409, ALREADY_PURCHASED);
		assertNothingRemains(saturday.eventId(), 2);
		assertSessionOpens(checkout(bob, saturday.eventId()));
	}

	// Case 131
	@Test
	void whoeverBoughtInTheSecondFunctionCannotOpenAPurchaseSessionForTheFirst() {
		buyPlaces(ana, saturdayFloor, 3);

		assertProblem(checkout(ana, friday.eventId()), 409, ALREADY_PURCHASED);
		assertNothingRemains(friday.eventId(), 3);
	}

	// Case 131
	@Test
	void whoeverIsPayingInOneFunctionCannotOpenAPurchaseSessionForTheOther() {
		String reservation = reserved(ana, friday.eventId(),
				seatsBody(friday.zoneId(), friday.seat(0), friday.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);

		assertProblem(checkout(ana, saturday.eventId()), 409, ALREADY_PURCHASED);
		assertNothingRemains(saturday.eventId(), 2);
	}

	// Case 131
	@Test
	void afterARefundTheBuyerCanBuyInTheOtherFunction() {
		String refunded = buySeats(ana, friday, 0);
		fixtures.refund(refunded);
		assertTheWholeLimitRemains(saturday.eventId());
		assertSessionOpens(checkout(ana, saturday.eventId()));

		buySeats(ana, saturday, 0, 1);

		assertThat(longs(tickets(ana), "$[*].eventId")).containsExactly(saturday.eventId(), saturday.eventId());
	}

	// Case 131
	@Test
	void afterADeclinedPaymentTheBuyerCanBuyInTheOtherFunction() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		// The second rejection gives the seat back.
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		assertTheWholeLimitRemains(saturday.eventId());
		assertSessionOpens(checkout(ana, saturday.eventId()));

		buySeats(ana, saturday, 0);

		assertThat(longs(tickets(ana), "$[*].eventId")).containsExactly(saturday.eventId());
	}

	// ---------------------------------------------------------------- two requests at once

	// Case 131
	@ParameterizedTest
	@ValueSource(strings = { "PAID", "PENDING" })
	void payingInOneFunctionWhenThereIsAlreadyAPurchaseInTheOtherIsRejectedAndFreesTheSeat(String status) {
		String reservation = reserved(ana, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(0)));
		// It got in after the reservation was made: Redis does not know about this purchase.
		fixtures.order(anaId, friday.eventId(), friday.zoneId(), 1, status);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, ALREADY_PURCHASED);

		assertThat(ticketCodes(ana)).isEmpty();
		assertReservationGone(ana, reservation);
		assertThat(seatStatuses(saturday.eventId(), saturday.zoneId())).containsEntry(saturday.seat(0), "FREE");
	}

	// Case 131
	@RepeatedTest(5)
	void reservingInTwoFunctionsAtOnceEndsWithAPurchaseInOnlyOne() {
		List<MvcTestResult> reservations = performSimultaneously(List.of(
				reserveRequest(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0))),
				reserveRequest(ana, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(0)))));
		List<String> made = reservations.stream().filter(result -> result.getResponse().getStatus() == 201)
				.map(result -> text(result, "$.id")).toList();
		assertThat(made).isNotEmpty();

		List<MvcTestResult> payments = performSimultaneously(
				made.stream().map(id -> payRequest(ana, id, APPROVED_CARD)).toList());

		List<MvcTestResult> accepted = payments.stream().filter(result -> result.getResponse().getStatus() == 202).toList();
		assertThat(accepted).hasSize(1);
		awaitStatus(ana, text(accepted.getFirst(), "$.id"), "PAID");
		assertThat(ticketCodes(ana)).hasSize(1);
	}

	// Case 131
	@ParameterizedTest
	@CsvSource({ "PAID, PAID", "PAID, PENDING", "PENDING, PAID", "PENDING, PENDING" })
	void theDatabaseRejectsTwoActiveOrdersOfAnAccountInTwoFunctions(String first, String second) {
		fixtures.order(anaId, friday.eventId(), friday.zoneId(), 1, first);

		assertThatThrownBy(() -> fixtures.order(anaId, saturday.eventId(), saturday.zoneId(), 1, second))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// Case 131
	@Test
	void theDatabaseRejectsTwoActiveOrdersWhenNeitherIsInTheFirstFunction() {
		SeatedEvent sunday = anotherFunction(32);
		fixtures.order(anaId, sunday.eventId(), sunday.zoneId(), 1, "PAID");

		assertThatThrownBy(() -> fixtures.order(anaId, saturday.eventId(), saturday.zoneId(), 1, "PAID"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// Case 131
	@Test
	void theDatabaseAcceptsOrdersInUnrelatedEventsAndOfOtherAccounts() {
		SeatedEvent unrelated = anotherEventInTheSameVenue(friday);
		fixtures.order(anaId, friday.eventId(), friday.zoneId(), 1, "PAID");

		assertThatCode(() -> fixtures.order(anaId, unrelated.eventId(), unrelated.zoneId(), 1, "PAID"))
				.doesNotThrowAnyException();
		assertThatCode(() -> fixtures.order(fixtures.accountId(bob.email()), saturday.eventId(), saturday.zoneId(), 1,
				"PAID")).doesNotThrowAnyException();
	}

	// ---------------------------------------------------------------- the limit per card

	// Case 131
	@Test
	void theLimitPerCardCountsThePlacesOfEveryFunction() {
		buySeatsWithCard(APPROVED_CARD, ana, friday, 0, 1, 2);
		String reservation = reserved(bob, saturday.eventId(), quantityBody(saturdayFloor.zoneId(), 2));

		assertProblem(pay(bob, reservation, APPROVED_CARD), 409, "CARD_LIMIT_EXCEEDED");

		assertThat(ticketCodes(bob)).isEmpty();
	}

	// Case 131
	@Test
	void theSameCardCanReachTheLimitBetweenTwoFunctions() {
		buySeatsWithCard(APPROVED_CARD, ana, friday, 0, 1, 2);

		buySeatsWithCard(APPROVED_CARD, bob, saturday, 0);

		assertThat(ticketCodes(bob)).hasSize(1);
	}

	// Case 161
	@RepeatedTest(10)
	void accountsPayingAtOnceInTwoFunctionsWithTheSameCardAreHeldToTheCardLimit() {
		// Two places each, alternating functions: only two of the eight fit in the limit of four.
		List<Buyer> buyers = newBuyers(8);
		List<MockMvcRequestBuilder> payments = new ArrayList<>();
		for (int i = 0; i < buyers.size(); i++) {
			GeneralEvent function = i % 2 == 0 ? fridayFloor : saturdayFloor;
			String reservation = reserved(buyers.get(i), function.eventId(), quantityBody(function.zoneId(), 2));
			payments.add(payRequest(buyers.get(i), reservation, APPROVED_CARD));
		}

		List<MvcTestResult> results = performSimultaneously(payments);

		assertThat(count(results, 202)).isBetween(1L, 2L);
		int places = 0;
		for (int i = 0; i < results.size(); i++) {
			if (results.get(i).getResponse().getStatus() == 202) {
				awaitStatus(buyers.get(i), text(results.get(i), "$.id"), "PAID");
			}
			else {
				assertProblem(results.get(i), 409, "CARD_LIMIT_EXCEEDED");
			}
			places += ticketCodes(buyers.get(i)).size();
		}
		assertThat(places).as("places of the card in both functions").isBetween(2, 4);
	}

}
