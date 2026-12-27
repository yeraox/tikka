package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 19 to 22 with the default times: a purchase session lasts 10 minutes and one
 * extension adds 5. Expiry itself is covered in {@link CheckoutSessionExpiryTests}.
 */
class CheckoutSessionTests extends BookingApiTest {

	private static final Duration TEN_MINUTES = Duration.ofMinutes(10);

	private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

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

	private static Instant millis(Instant instant) {
		return instant.truncatedTo(ChronoUnit.MILLIS);
	}

	private static void pause(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	// ---------------------------------------------------------------- case 19

	// Case 19
	@Test
	void openingAPurchaseSessionReturnsItsEndTenMinutesAhead() {
		Instant before = Instant.now();
		MvcTestResult opened = checkout(ana, show.eventId());
		Instant after = Instant.now();

		assertThat(expiresAt(opened)).isBetween(before.plus(TEN_MINUTES).minusSeconds(10),
				after.plus(TEN_MINUTES).plusSeconds(10));
	}

	// Case 19
	@Test
	void theSessionSaysWhichEventItIsForAndThatItIsNotExtended() {
		MvcTestResult opened = checkout(ana, show.eventId());

		assertThat(number(opened, "$.eventId")).isEqualTo((int) show.eventId());
		assertThat(flag(opened, "$.extended")).isFalse();
	}

	// Case 19
	@Test
	void openingTheSessionAgainForTheSameEventReturnsTheSameEnd() {
		Instant first = expiresAt(checkout(ana, show.eventId()));
		pause(300);

		Instant second = expiresAt(checkout(ana, show.eventId()));

		assertThat(millis(second)).isEqualTo(millis(first));
	}

	// Case 19
	@Test
	void eachBuyerHasTheirOwnSessionForAnEvent() {
		Instant anas = expiresAt(checkout(ana, show.eventId()));
		pause(300);

		Instant bobs = expiresAt(checkout(bob, show.eventId()));

		assertThat(bobs).isAfter(anas);
	}

	// ---------------------------------------------------------------- case 20

	// Case 20
	@Test
	void aSeatedReservationExpiresWhenTheSessionEnds() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		pause(300);

		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(created).hasStatus(201);
		assertThat(millis(expiresAt(created))).isEqualTo(millis(sessionEnd));
	}

	// Case 20
	@Test
	void aGeneralReservationExpiresWhenTheSessionEnds() {
		Instant sessionEnd = expiresAt(checkout(ana, party.eventId()));
		pause(300);

		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 2));

		assertThat(created).hasStatus(201);
		assertThat(millis(expiresAt(created))).isEqualTo(millis(sessionEnd));
	}

	// Case 20
	@Test
	void viewingTheReservationShowsTheSessionEnd() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		pause(300);
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(millis(expiresAt(view(ana, id)))).isEqualTo(millis(sessionEnd));
	}

	// ---------------------------------------------------------------- case 21 (no session)

	// Case 21
	@Test
	void reservingSeatsWithoutASessionIsRejectedAndTheSeatStaysFree() {
		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// Case 21
	@Test
	void reservingGeneralPlacesWithoutASessionIsRejectedAndNoPlaceIsHeld() {
		assertProblem(reserveWithoutCheckout(ana, party.eventId(), quantityBody(party.zoneId(), 3)),
				409, "CHECKOUT_EXPIRED");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	// Case 21
	@Test
	void aSessionForAnotherEventDoesNotAllowReserving() {
		checkout(ana, party.eventId());

		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// Case 21
	@Test
	void anotherBuyersSessionDoesNotAllowReserving() {
		checkout(ana, show.eventId());

		assertProblem(reserveWithoutCheckout(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");
		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// ---------------------------------------------------------------- case 22

	// Case 22
	@Test
	void extendingOnceAddsFiveMinutesToTheReservationFromTheSessionEnd() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		MvcTestResult extended = extend(ana, id);

		assertThat(extended).hasStatusOk();
		assertThat(millis(expiresAt(extended))).isEqualTo(millis(sessionEnd.plus(FIVE_MINUTES)));
	}

	// Case 22
	@Test
	void extendingOnceAlsoExtendsTheSession() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(extend(ana, id)).hasStatusOk();

		MvcTestResult session = checkout(ana, show.eventId());

		assertThat(millis(expiresAt(session))).isEqualTo(millis(sessionEnd.plus(FIVE_MINUTES)));
		assertThat(flag(session, "$.extended")).isTrue();
	}

	// Case 22
	@Test
	void theReservationAndTheSessionEndAtTheSameTimeAfterExtending() {
		checkout(ana, party.eventId());
		String id = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));
		Instant reservationEnd = expiresAt(extend(ana, id));

		assertThat(millis(expiresAt(checkout(ana, party.eventId())))).isEqualTo(millis(reservationEnd));
		assertThat(millis(expiresAt(view(ana, id)))).isEqualTo(millis(reservationEnd));
	}

	// Case 22
	@Test
	void aSecondExtensionIsRejectedAndChangesNothing() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(extend(ana, id)).hasStatusOk();

		assertProblem(extend(ana, id), 409, "EXTENSION_ALREADY_USED");

		assertThat(millis(expiresAt(checkout(ana, show.eventId())))).isEqualTo(millis(sessionEnd.plus(FIVE_MINUTES)));
		assertThat(millis(expiresAt(view(ana, id)))).isEqualTo(millis(sessionEnd.plus(FIVE_MINUTES)));
	}

}
