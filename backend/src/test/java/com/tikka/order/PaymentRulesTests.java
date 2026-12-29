package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 7 to 12: what is checked when paying, in the order the specification gives. */
class PaymentRulesTests extends OrderApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(8);
		ana = newBuyer();
		bob = newBuyer();
	}

	private String ownReservation(Buyer buyer, int... positions) {
		long[] ids = java.util.Arrays.stream(positions).mapToLong(show::seat).toArray();
		return reserved(buyer, show.eventId(), seatsBody(show.zoneId(), ids));
	}

	// ---------------------------------------------------------------- session and ownership (case 7)

	@Test
	void payingWithoutASessionIsUnauthorized() {
		String reservation = ownReservation(ana, 0);

		MockMvcRequestBuilder request = withCsrf(mvc.post().uri("/api/reservations/{id}/orders", reservation))
				.contentType(MediaType.APPLICATION_JSON).content(cardBody(APPROVED_CARD));

		assertProblem(mvc.perform(request), 401, "AUTHENTICATION_REQUIRED");
		assertThat(view(ana, reservation)).hasStatusOk();
	}

	@Test
	void payingWithASessionButWithoutACsrfTokenIsForbidden() {
		String reservation = ownReservation(ana, 0);

		MockMvcRequestBuilder request = mvc.post().uri("/api/reservations/{id}/orders", reservation)
				.cookie(ana.session()).contentType(MediaType.APPLICATION_JSON).content(cardBody(APPROVED_CARD));

		assertProblem(mvc.perform(request), 403, "ACCESS_DENIED");
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("HELD");
	}

	@Test
	void payingAnotherPersonsReservationIsNotFound() {
		String reservation = ownReservation(ana, 0);

		assertProblem(pay(bob, reservation, APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void payingAnotherPersonsReservationLeavesItUntouched() {
		String reservation = ownReservation(ana, 0);

		pay(bob, reservation, APPROVED_CARD);

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(isNullAt(viewed, "$.expiresAt")).isFalse();
		assertThat(tickets(bob)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void payingAReservationThatDoesNotExistIsNotFound() {
		assertProblem(pay(ana, UUID.randomUUID().toString(), APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void payingAReservationWhoseIdIsNotAUuidIsNotFound() {
		assertProblem(pay(ana, "not-a-uuid", APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void payingAReleasedReservationIsNotFound() {
		String reservation = ownReservation(ana, 0);
		assertThat(release(ana, reservation)).hasStatus(204);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- the card format (case 10)

	@ParameterizedTest
	@ValueSource(strings = { "424242424242", "42424242424242424242", "4242a24242424242", "", "   ", "-4242424242424242" })
	void aCardWithAnInvalidFormatIsRejected(String card) {
		String reservation = ownReservation(ana, 0);

		assertProblem(pay(ana, reservation, card), 400, "VALIDATION_ERROR");
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"cardNumber\": null}", "{\"other\": \"4242424242424242\"}" })
	void aBodyWithoutAUsableCardNumberIsRejected(String body) {
		String reservation = ownReservation(ana, 0);

		assertProblem(mvc.perform(payRequestWithBody(ana, reservation, body)), 400, "VALIDATION_ERROR");
	}

	@Test
	void aRejectedCardLeavesTheReservationHeldWithItsTimerRunning() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		Instant before = expiresAt(created);

		pay(ana, reservation, "1234");

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(expiresAt(viewed)).isEqualTo(before);
	}

	@Test
	void aRejectedCardCreatesNoOrderSoThePaymentCanBeMadeLaterAsTheFirstAttempt() {
		String reservation = ownReservation(ana, 0);
		pay(ana, reservation, "1234");

		MvcTestResult paid = pay(ana, reservation, APPROVED_CARD);

		assertThat(paid).hasStatus(202);
		assertThat(number(paid, "$.attempt")).isEqualTo(1);
	}

	@Test
	void theCardFormatIsCheckedBeforeLookingForTheReservation() {
		assertProblem(pay(ana, UUID.randomUUID().toString(), "1234"), 400, "VALIDATION_ERROR");
	}

	@ParameterizedTest
	@ValueSource(strings = { "4242424242424", "4242424242424242424", "5555555555554444" })
	void cardsOfThirteenToNineteenDigitsAreAccepted(String card) {
		String reservation = ownReservation(ana, 0);

		MvcTestResult paid = pay(ana, reservation, card);

		assertThat(paid).hasStatus(202);
		assertThat(text(paid, "$.cardLast4")).isEqualTo(card.substring(card.length() - 4));
	}

	@Test
	void aThirteenDigitCardThatIsNotListedAsDeclinedOrSilentIsApproved() {
		String reservation = ownReservation(ana, 0);
		String orderId = payAccepted(ana, reservation, "4242424242424");

		awaitStatus(ana, orderId, "PAID");

		assertThat(ticketCodes(ana)).hasSize(1);
	}

	// ---------------------------------------------------------------- paying twice (case 8)

	@Test
	void payingTheSameReservationTwiceInARowIsPaymentInProgress() {
		String reservation = ownReservation(ana, 0, 1);
		payAccepted(ana, reservation, APPROVED_CARD);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, "PAYMENT_IN_PROGRESS");
	}

	@Test
	void payingTwiceInARowLeavesASingleOrderWithTheRightTickets() {
		String reservation = ownReservation(ana, 0, 1);
		String orderId = payAccepted(ana, reservation, APPROVED_CARD);
		pay(ana, reservation, APPROVED_CARD);

		awaitStatus(ana, orderId, "PAID");

		assertThat(ticketCodes(ana)).hasSize(2);
	}

	@Test
	void payingTwiceAtTheSameInstantCreatesExactlyOneOrder() {
		String reservation = ownReservation(ana, 0, 1);
		MockMvcRequestBuilder first = payRequest(ana, reservation, APPROVED_CARD);
		MockMvcRequestBuilder second = payRequest(ana, reservation, APPROVED_CARD);

		List<MvcTestResult> results = performSimultaneously(List.of(first, second));

		assertThat(count(results, 202)).isEqualTo(1);
		assertThat(count(results, 409)).isEqualTo(1);
		results.stream().filter(result -> result.getResponse().getStatus() == 409)
				.forEach(result -> assertProblem(result, 409, "PAYMENT_IN_PROGRESS"));
		String orderId = text(results.stream().filter(result -> result.getResponse().getStatus() == 202)
				.findFirst().orElseThrow(), "$.id");
		awaitStatus(ana, orderId, "PAID");
		assertThat(ticketCodes(ana)).hasSize(2);
	}

	// ---------------------------------------------------------------- extending or releasing while paying (case 9)

	@Test
	void extendingAReservationInPaymentIsPaymentInProgress() {
		String reservation = ownReservation(ana, 0);
		payAccepted(ana, reservation, SILENT_CARD);

		assertProblem(extend(ana, reservation), 409, "PAYMENT_IN_PROGRESS");
	}

	@Test
	void releasingAReservationInPaymentIsPaymentInProgress() {
		String reservation = ownReservation(ana, 0);
		payAccepted(ana, reservation, SILENT_CARD);

		assertProblem(release(ana, reservation), 409, "PAYMENT_IN_PROGRESS");
	}

	@Test
	void aReservationInPaymentKeepsItsSeatsAfterTryingToExtendAndRelease() {
		String reservation = ownReservation(ana, 0, 1);
		payAccepted(ana, reservation, SILENT_CARD);

		extend(ana, reservation);
		release(ana, reservation);

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("PAYING");
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactlyInAnyOrder(show.seat(0), show.seat(1));
	}

	// ---------------------------------------------------------------- one purchase per account (case 11, phase 11 case 55)

	@Test
	void whatWasAlreadyBoughtPreventsReservingAgain() {
		buySeats(ana, show, 0, 1, 2);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(3), show.seat(4))),
				409, "ALREADY_PURCHASED_IN_EVENT");
	}

	@Test
	void aRejectionForAnEarlierPurchaseHoldsNothingMore() {
		buySeats(ana, show, 0, 1, 2);

		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(3)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void reservingWhatWouldStillFitInTheLimitIsRejectedToo() {
		buySeats(ana, show, 0, 1, 2);

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(3))),
				409, "ALREADY_PURCHASED_IN_EVENT");
	}

	@Test
	void whatWasAlreadyBoughtInAGeneralZonePreventsReservingAgainToo() {
		GeneralEvent party = generalEvent(20);
		buyPlaces(ana, party, 3);

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 2)),
				409, "ALREADY_PURCHASED_IN_EVENT");
		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 1)),
				409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(17);
	}

	@Test
	void whatAnotherBuyerBoughtDoesNotCountAgainstMyAccountLimit() {
		buySeats(bob, show, 0, 1, 2, 3);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(4), show.seat(5), show.seat(6),
				show.seat(7)))).hasStatus(201);
	}

	@Test
	void whatWasBoughtInAnotherEventDoesNotCountAgainstTheAccountLimit() {
		SeatedEvent other = seatedEvent(5);
		buySeats(ana, other, 0, 1, 2, 3);

		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1),
				show.seat(2), show.seat(3)))).hasStatus(201);
	}

	@Test
	void ifTheEventLimitDropsBelowTheReservationPayingIsRejectedAndTheReservationStaysHeld() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String reservation = idOfCreated(created);
		Instant before = expiresAt(created);
		fixtures.purchaseLimit(show.eventId(), 1);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, "PURCHASE_LIMIT_EXCEEDED");

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(Duration.between(before, expiresAt(viewed)).abs()).isLessThan(Duration.ofSeconds(5));
	}

	// ---------------------------------------------------------------- card limit (case 12)

	@Test
	void theCardLimitAppliesAcrossAccounts() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0, 1);
		String reservation = ownReservation(bob, 2);

		assertProblem(pay(bob, reservation, APPROVED_CARD), 409, "CARD_LIMIT_EXCEEDED");
	}

	@Test
	void whenTheCardLimitIsExceededTheReservationStaysHeldWithItsTimerRunning() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0, 1);
		MvcTestResult created = reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(2)));
		String reservation = idOfCreated(created);
		Instant before = expiresAt(created);

		pay(bob, reservation, APPROVED_CARD);

		MvcTestResult viewed = view(bob, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(Duration.between(before, expiresAt(viewed)).abs()).isLessThan(Duration.ofSeconds(5));
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(2));
	}

	@Test
	void whenTheCardLimitIsExceededNoOrderExistsAndAnotherCardPaysAsTheFirstAttempt() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0, 1);
		String reservation = ownReservation(bob, 2);
		pay(bob, reservation, APPROVED_CARD);

		MvcTestResult paid = pay(bob, reservation, "5555555555554444");

		assertThat(paid).hasStatus(202);
		assertThat(number(paid, "$.attempt")).isEqualTo(1);
		awaitStatus(bob, text(paid, "$.id"), "PAID");
		assertThat(ticketCodes(bob)).hasSize(1);
		assertThat(ticketCodes(ana)).hasSize(2);
	}

	@Test
	void theCardLimitIsReachedExactlyButNotExceededWhenTheTotalEqualsTheLimit() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0);
		String reservation = ownReservation(bob, 1);

		assertThat(pay(bob, reservation, APPROVED_CARD)).hasStatus(202);
	}

	@Test
	void anotherCardIsNotAffectedByTheLimitOfTheFirstCard() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0, 1);
		String reservation = ownReservation(bob, 2);

		assertThat(pay(bob, reservation, "5555555555554444")).hasStatus(202);
	}

	@Test
	void theCardLimitOfOneEventDoesNotAffectAnotherEvent() {
		fixtures.purchaseLimit(show.eventId(), 2);
		buySeatsWithCard(APPROVED_CARD, ana, show, 0, 1);
		SeatedEvent other = seatedEvent(3);
		String reservation = reserved(bob, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));

		assertThat(pay(bob, reservation, APPROVED_CARD)).hasStatus(202);
	}

	// ---------------------------------------------------------------- PostgreSQL has the last word

	@Test
	void whenPostgresqlSaysTheSeatsBelongToAnotherSaleThePaymentIsRejectedAndTheReservationReleased() {
		// Redis does not know about this sale: it is arranged directly in PostgreSQL.
		String reservation = ownReservation(ana, 0);
		UUID otherSale = fixtures.order(fixtures.accountId(bob.email()), show.eventId(), show.zoneId(), 1, "PAID");
		fixtures.orderSeat(otherSale, show.eventId(), show.seat(0), true);

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, "SEATS_UNAVAILABLE");
		assertReservationGone(ana, reservation);
	}

	@Test
	void whenPostgresqlSaysTheZoneIsFullThePaymentIsRejectedAndTheReservationReleased() {
		GeneralEvent party = generalEvent(3);
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));
		fixtures.order(fixtures.accountId(bob.email()), party.eventId(), party.zoneId(), 2, "PAID");

		assertProblem(pay(ana, reservation, APPROVED_CARD), 409, "SEATS_UNAVAILABLE");
		assertReservationGone(ana, reservation);
	}

	@Test
	void whenPostgresqlRejectsTheSeatsNoTicketIsIssued() {
		String reservation = ownReservation(ana, 0);
		UUID otherSale = fixtures.order(fixtures.accountId(bob.email()), show.eventId(), show.zoneId(), 1, "PAID");
		fixtures.orderSeat(otherSale, show.eventId(), show.seat(0), true);

		pay(ana, reservation, APPROVED_CARD);

		assertThat(tickets(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

}
