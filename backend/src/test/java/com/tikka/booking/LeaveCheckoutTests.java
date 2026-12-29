package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;

/**
 * Leaving the purchase: DELETE /api/events/{id}/checkout, cases 1 to 8. Without a live reservation in
 * the event it ends the buyer's session; with one it changes nothing.
 */
class LeaveCheckoutTests extends PaymentApiTest {

	private static final Duration TEN_MINUTES = Duration.ofMinutes(10);

	/** Time let pass between two sessions, so a clock that was not restarted (or was, wrongly) shows. */
	private static final Duration PAUSE = Duration.ofMillis(1500);

	private static final Duration TOLERANCE = Duration.ofSeconds(5);

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		party = generalEvent(10);
		ana = newBuyer();
		bob = newBuyer();
	}

	private MvcTestResult leave(Buyer buyer, long eventId) {
		return mvc.perform(as(buyer, mvc.delete().uri("/api/events/{eventId}/checkout", eventId)));
	}

	private static Instant millis(Instant instant) {
		return instant.truncatedTo(ChronoUnit.MILLIS);
	}

	private static void pause() {
		waitUntilAfter(Instant.now(), PAUSE);
	}

	/** Opens a session and requires it to be a new one: ten minutes from now and not extended. */
	private Instant assertStartsAFullSession(Buyer buyer, long eventId) {
		Instant before = Instant.now();
		MvcTestResult opened = checkout(buyer, eventId);
		Instant after = Instant.now();

		Instant end = expiresAt(opened);
		assertThat(end).isBetween(before.plus(TEN_MINUTES).minus(TOLERANCE), after.plus(TEN_MINUTES).plus(TOLERANCE));
		assertThat(flag(opened, "$.extended")).isFalse();
		return end;
	}

	private void assertSessionStillEndsAt(Buyer buyer, long eventId, Instant end) {
		assertThat(millis(expiresAt(checkout(buyer, eventId)))).isEqualTo(millis(end));
	}

	// ---------------------------------------------------------------- without a reservation

	// Case 1
	@Test
	void afterLeavingWithoutAReservationTheNextSessionStartsAgainInFull() {
		Instant first = expiresAt(checkout(ana, show.eventId()));
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		Instant second = assertStartsAFullSession(ana, show.eventId());
		assertThat(second).isAfter(first.plusSeconds(1));
	}

	// Case 2
	@Test
	void afterLeavingReservingSeatsNeedsANewSession() {
		checkout(ana, show.eventId());
		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// Case 2
	@Test
	void afterLeavingReservingGeneralPlacesNeedsANewSession() {
		checkout(ana, party.eventId());
		assertThat(leave(ana, party.eventId())).hasStatus(204);

		assertProblem(reserveWithoutCheckout(ana, party.eventId(), quantityBody(party.zoneId(), 2)),
				409, "CHECKOUT_EXPIRED");
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	// ---------------------------------------------------------------- with a live reservation

	// Case 3
	@Test
	void leavingWithALiveSeatedReservationChangesNothing() {
		Instant end = expiresAt(checkout(ana, show.eventId()));
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertThat(millis(expiresAt(view(ana, id)))).isEqualTo(millis(end));
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
		assertSessionStillEndsAt(ana, show.eventId(), end);
	}

	// Case 3
	@Test
	void leavingWithALiveGeneralReservationChangesNothing() {
		Instant end = expiresAt(checkout(ana, party.eventId()));
		String id = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		pause();

		assertThat(leave(ana, party.eventId())).hasStatus(204);

		assertThat(millis(expiresAt(view(ana, id)))).isEqualTo(millis(end));
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);
		assertSessionStillEndsAt(ana, party.eventId(), end);
	}

	// Case 3
	@Test
	void leavingWhileTheReservationIsBeingPaidChangesNothingAndThePaymentCompletes() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		// The gateway stays silent, so the reservation is surely still PAYING when the buyer leaves.
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("PAYING");

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("PAYING");
		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();
		awaitStatus(ana, orderId, "PAID");
		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(1);
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD");
	}

	// Case 3
	@Test
	void leavingWhileTheReservationIsBeingPaidKeepsTheSessionForTheRetry() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		// Extended, so the session is told apart from a new one. While paying it cannot be asked for (case 58).
		assertThat(extend(ana, reservation)).hasStatusOk();
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertThat(webhook(orderId, "DECLINED")).hasStatusOk();
		assertThat(text(view(ana, reservation), "$.status")).isEqualTo("HELD");
		MvcTestResult session = checkout(ana, show.eventId());
		assertThat(session.getResponse().getStatus()).isBetween(200, 299);
		assertThat(flag(session, "$.extended")).isTrue();
	}

	// ---------------------------------------------------------------- nothing to end

	// Case 4
	@Test
	void leavingWithoutASessionIsAccepted() {
		assertThat(leave(ana, show.eventId())).hasStatus(204);
	}

	// Case 4
	@Test
	void leavingTwiceIsAccepted() {
		checkout(ana, show.eventId());

		assertThat(leave(ana, show.eventId())).hasStatus(204);
		assertThat(leave(ana, show.eventId())).hasStatus(204);
	}

	// ---------------------------------------------------------------- only that buyer and that event

	// Case 5
	@Test
	void leavingDoesNotTouchAnotherBuyersSession() {
		Instant bobsEnd = expiresAt(checkout(bob, show.eventId()));
		checkout(ana, show.eventId());
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertSessionStillEndsAt(bob, show.eventId(), bobsEnd);
	}

	// Case 5
	@Test
	void leavingDoesNotTouchTheBuyersSessionInAnotherEvent() {
		Instant partyEnd = expiresAt(checkout(ana, party.eventId()));
		checkout(ana, show.eventId());
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertSessionStillEndsAt(ana, party.eventId(), partyEnd);
	}

	// Cases 1 and 5
	@Test
	void reservationsOfOtherBuyersOrInOtherEventsDoNotKeepTheSessionAlive() {
		reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));
		Instant first = expiresAt(checkout(ana, show.eventId()));
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		Instant second = assertStartsAFullSession(ana, show.eventId());
		assertThat(second).isAfter(first.plusSeconds(1));
	}

	// ---------------------------------------------------------------- once the reservation is gone

	// Case 6
	@Test
	void afterReleasingTheReservationLeavingEndsTheSession() {
		Instant first = expiresAt(checkout(ana, show.eventId()));
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(release(ana, id).getResponse().getStatus()).isBetween(200, 299);
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");
		Instant second = assertStartsAFullSession(ana, show.eventId());
		assertThat(second).isAfter(first.plusSeconds(1));
	}

	// Cases 1 and 6
	@Test
	void theSessionAfterAnExtendedOneIsNotExtended() {
		checkout(ana, show.eventId());
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(extend(ana, id)).hasStatusOk();
		assertThat(release(ana, id).getResponse().getStatus()).isBetween(200, 299);

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertStartsAFullSession(ana, show.eventId());
	}

	// Case 7, as changed by 57
	@Test
	void afterPayingLeavingIsAcceptedButTheBuyerCannotStartAgain() {
		buySeats(ana, show, 0);

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		assertProblem(checkout(ana, show.eventId()), 409, "ALREADY_PURCHASED_IN_EVENT");
		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1))),
				409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(1), "FREE");
	}

	// Case 7, with a refund (59) so that the buyer may start again
	@Test
	void afterPayingLeavingEndsTheSessionSoARefundedBuyerStartsAFullOne() {
		Instant first = expiresAt(checkout(ana, show.eventId()));
		String orderId = buySeats(ana, show, 0);
		pause();

		assertThat(leave(ana, show.eventId())).hasStatus(204);

		fixtures.refund(orderId);
		Instant second = assertStartsAFullSession(ana, show.eventId());
		assertThat(second).isAfter(first.plusSeconds(1));
		MvcTestResult again = reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));
		assertThat(again).hasStatus(201);
		assertThat(millis(expiresAt(again))).isEqualTo(millis(second));
	}

	// ---------------------------------------------------------------- buyers only

	// Case 8
	@Test
	void anAnonymousVisitorCannotLeaveAPurchase() {
		assertProblem(mvc.perform(withCsrf(mvc.delete().uri("/api/events/{eventId}/checkout", show.eventId()))),
				401, "AUTHENTICATION_REQUIRED");
	}

	// Case 8
	@Test
	void anOrganizerCannotLeaveAPurchase() {
		assertProblem(leave(newAccountWithRole("ORGANIZER"), show.eventId()), 403, "ACCESS_DENIED");
	}

	// Case 8
	@Test
	void anAdministratorCannotLeaveAPurchase() {
		assertProblem(leave(newAccountWithRole("ADMIN"), show.eventId()), 403, "ACCESS_DENIED");
	}

}
