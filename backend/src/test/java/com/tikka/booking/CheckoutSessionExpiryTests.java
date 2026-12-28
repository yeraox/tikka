package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 21 (expired session) and 23, with short times. The sweep runs once an hour, so
 * expiry must hold from the stored instant and the clock alone.
 */
@SpringBootTest(properties = {
		"tikka.reservation.duration=PT2S",
		"tikka.reservation.extension=PT4S",
		"tikka.reservation.sweep-interval=PT1H" })
class CheckoutSessionExpiryTests extends BookingApiTest {

	private static final Duration CLEARLY_EXPIRED = Duration.ofMillis(700);

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		party = generalEvent(10);
		ana = newBuyer();
	}

	// Case 21
	@Test
	void reservingAfterTheSessionExpiredIsRejectedAndNothingIsHeld() {
		Instant sessionEnd = expiresAt(checkout(ana, show.eventId()));
		waitUntilAfter(sessionEnd, CLEARLY_EXPIRED);

		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "CHECKOUT_EXPIRED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// Case 23
	@Test
	void whenTheSessionExpiresTheSeatsOfItsReservationAreFreeAgain() {
		checkout(ana, show.eventId());
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(created).hasStatus(201);
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactlyInAnyOrder(show.seat(0), show.seat(1));

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE")
				.containsEntry(show.seat(1), "FREE");
	}

	// Case 23
	@Test
	void whenTheSessionExpiresTheGeneralPlacesReturnAndANewSessionCanBeOpened() {
		checkout(ana, party.eventId());
		MvcTestResult created = reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		assertThat(created).hasStatus(201);
		// The end of the session it was really made in: on a slow machine the first one may have expired by now.
		Instant oldEnd = expiresAt(created);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(7);

		waitUntilAfter(oldEnd, CLEARLY_EXPIRED);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
		MvcTestResult reopened = checkout(ana, party.eventId());
		assertThat(expiresAt(reopened)).isAfter(oldEnd);
		assertThat(flag(reopened, "$.extended")).isFalse();
		assertThat(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3))).hasStatus(201);
	}

}
