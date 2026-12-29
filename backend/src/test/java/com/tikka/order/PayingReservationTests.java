package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 1, 2, 4, 5 and 6: paying a reservation with a card that approves. */
class PayingReservationTests extends OrderApiTest {

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(5);
		party = generalEvent(10);
		ana = newBuyer();
	}

	// ---------------------------------------------------------------- the order that comes back

	@Test
	void payingAReservationIsAcceptedWithAPendingOrderForThoseSeats() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202).bodyJson().isLenientlyEqualTo("""
				{"status": "PENDING", "reservationId": "%s", "eventId": %d, "zoneId": %d, "quantity": 2,
				 "attempt": 1, "cardLast4": "4242", "tickets": []}"""
				.formatted(reservation, show.eventId(), show.zoneId()));
	}

	@Test
	void theOrderHasAnIdentifierThatIsAUuid() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(UUID.fromString(text(paid, "$.id"))).isNotNull();
	}

	@Test
	void theAmountOfASeatedOrderIsThePriceTimesTheSeats() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(text(paid, "$.amount")).isEqualTo("100.00");
	}

	@Test
	void theAmountOfAGeneralOrderIsThePriceTimesThePlaces() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(number(paid, "$.quantity")).isEqualTo(3);
		assertThat(text(paid, "$.amount")).isEqualTo("90.00");
	}

	@Test
	void theOrderShowsOnlyTheLastFourDigitsOfTheCard() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		MvcTestResult paid = pay(ana, reservation, SILENT_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(text(paid, "$.cardLast4")).isEqualTo("9999");
	}

	@Test
	void theOrderNeverExposesTheCardNumberWhenItIsCreated() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(body(paid)).doesNotContain(APPROVED_CARD).doesNotContain("cardNumber");
	}

	@Test
	void theOrderNeverExposesTheCardNumberWhenItIsConsultedOnceSettled() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAndSettle(ana, reservation);

		assertThat(body(order(ana, orderId))).doesNotContain(APPROVED_CARD).doesNotContain("cardNumber");
		assertThat(body(tickets(ana))).doesNotContain(APPROVED_CARD).doesNotContain("cardNumber");
	}

	@Test
	void anOrderCanBeConsultedByItsOwner() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		assertThat(order(ana, orderId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"id": "%s", "status": "PENDING", "reservationId": "%s", "eventId": %d, "zoneId": %d,
				 "quantity": 2, "amount": "100.00", "attempt": 1, "cardLast4": "9999", "tickets": []}"""
				.formatted(orderId, reservation, show.eventId(), show.zoneId()));
	}

	// ---------------------------------------------------------------- the reservation while paying

	@Test
	void aFreshReservationIsHeldAndHasAnExpiry() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(created).hasStatus(201);
		assertThat(text(created, "$.status")).isEqualTo("HELD");
		assertThat(isNullAt(created, "$.expiresAt")).isFalse();
	}

	@Test
	void payingMovesTheReservationToPayingWithoutAnExpiry() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, reservation, SILENT_CARD);

		MvcTestResult viewed = view(ana, reservation);

		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("PAYING");
		assertThat(isNullAt(viewed, "$.expiresAt")).isTrue();
	}

	@Test
	void aReservationInPaymentIsListedAsPayingWithoutAnExpiry() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, reservation, SILENT_CARD);

		MvcTestResult listed = myReservations(ana);

		assertThat(listed).hasStatusOk();
		assertThat(texts(listed, "$[*].id")).containsExactly(reservation);
		assertThat(texts(listed, "$[*].status")).containsExactly("PAYING");
		assertThat(isNullAt(listed, "$[0].expiresAt")).isTrue();
	}

	@Test
	void theSeatsOfAReservationInPaymentAreStillHeldForEveryoneElse() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactlyInAnyOrder(show.seat(0), show.seat(1));
	}

	@Test
	void theSeatsOfAReservationInPaymentCannotBeReservedByAnotherBuyer() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, reservation, SILENT_CARD);

		assertProblem(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "SEATS_UNAVAILABLE");
	}

	// ---------------------------------------------------------------- an approved payment (case 2)

	@Test
	void withACardThatApprovesTheOrderEndsPaid() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, APPROVED_CARD);

		MvcTestResult settled = awaitStatus(ana, orderId, "PAID");

		assertThat(text(settled, "$.status")).isEqualTo("PAID");
	}

	@Test
	void aPaidOrderHasOneTicketPerSeatWithUniqueCodes() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String orderId = payAccepted(ana, reservation, APPROVED_CARD);

		MvcTestResult settled = awaitStatus(ana, orderId, "PAID");

		List<String> codes = texts(settled, "$.tickets[*].code");
		assertThat(codes).hasSize(2);
		assertThat(new HashSet<>(codes)).hasSize(2);
		assertThat(ticketCodes(ana)).containsExactlyInAnyOrderElementsOf(codes);
	}

	@Test
	void ticketCodesLookLikeFourGroupsOfFourLettersAndDigits() {
		buySeats(ana, show, 0, 1, 2);

		assertThat(ticketCodes(ana)).hasSize(3).allSatisfy(code -> assertThat(code).matches(TICKET_CODE));
	}

	@Test
	void theTicketsOfAnOrderAreForTheSeatsThatWereReserved() {
		buySeats(ana, show, 1, 3);

		MvcTestResult mine = tickets(ana);

		assertThat(mine).hasStatusOk();
		assertThat(texts(mine, "$[*].row")).containsOnly("A");
		assertThat(longs(mine, "$[*].number")).containsExactlyInAnyOrder(2L, 4L);
	}

	@Test
	void theSeatsOfAPaidOrderAreListedAsSoldAndTheRestAsFree() {
		buySeats(ana, show, 0, 1);

		Map<Long, String> statuses = seatStatuses(show.eventId(), show.zoneId());

		assertThat(statuses).containsEntry(show.seat(0), "SOLD").containsEntry(show.seat(1), "SOLD")
				.containsEntry(show.seat(2), "FREE").containsEntry(show.seat(3), "FREE")
				.containsEntry(show.seat(4), "FREE");
	}

	@Test
	void soldSeatsCannotBeReservedByAnotherBuyer() {
		buySeats(ana, show, 0);

		assertProblem(reserve(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "SEATS_UNAVAILABLE");
	}

	@Test
	void soldSeatsOfOneEventStayFreeInAnotherEventOfTheSameVenue() {
		SeatedEvent other = anotherEventInTheSameVenue(show);
		buySeats(ana, show, 0);

		assertThat(seatStatuses(other.eventId(), other.zoneId())).containsEntry(other.seat(0), "FREE");
		assertThat(reserve(newBuyer(), other.eventId(), seatsBody(other.zoneId(), other.seat(0)))).hasStatus(201);
	}

	// ---------------------------------------------------------------- general zone (case 4)

	@Test
	void aGeneralOrderCreatesAsManyTicketsAsPlacesWithoutRowOrNumber() {
		buyPlaces(ana, party, 3);

		MvcTestResult mine = tickets(ana);

		assertThat(mine).hasStatusOk();
		assertThat(texts(mine, "$[*].code")).hasSize(3);
		assertThat(texts(mine, "$[*].zoneName")).containsOnly("Floor");
		for (int i = 0; i < 3; i++) {
			assertThat(isNullAt(mine, "$[%d].row".formatted(i))).as("row of ticket %d", i).isTrue();
			assertThat(isNullAt(mine, "$[%d].number".formatted(i))).as("number of ticket %d", i).isTrue();
		}
	}

	@Test
	void thePlacesOfAPaidGeneralOrderAreNoLongerAvailable() {
		buyPlaces(ana, party, 3);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
	}

	@Test
	void thePlacesOfAPaidGeneralOrderStayTakenAfterTheReservationIsGone() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		payAndSettle(ana, reservation);

		assertReservationGone(ana, reservation);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
		assertThat(number(availability(party.eventId(), party.zoneId()), "$.capacity")).isEqualTo(10);
	}

	// ---------------------------------------------------------------- the reservation after paying (case 5)

	@Test
	void afterPayingTheReservationNoLongerExists() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		payAndSettle(ana, reservation);

		assertReservationGone(ana, reservation);
	}

	@Test
	void afterPayingTheReservationIsNotListed() {
		buySeats(ana, show, 0);

		assertThat(myReservations(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void afterPayingTheBuyerCannotReserveAgainInTheSameEvent() {
		buySeats(ana, show, 0);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1))),
				409, "ALREADY_PURCHASED_IN_EVENT");
	}

	@Test
	void payingTwiceTheSameReservationAfterItWasPaidFindsNoReservation() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAndSettle(ana, reservation);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

}
