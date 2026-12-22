package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** At most 10 reservation attempts per account and minute, rejected attempts included. */
class ReservationRateLimitTests extends BookingApiTest {

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() throws InterruptedException {
		avoidTheEndOfTheMinute();
		show = seatedEvent(5);
		ana = newBuyer();
	}

	/** The limit is a fixed one-minute window: do not start a test just before it rolls over. */
	private static void avoidTheEndOfTheMinute() throws InterruptedException {
		Instant now = Instant.now();
		int second = now.atZone(ZoneOffset.UTC).getSecond();
		if (second >= 45) {
			Thread.sleep(Duration.ofSeconds(61 - second).toMillis());
		}
	}

	/** An attempt that is rejected for another reason (an empty selection), to spend the allowance. */
	private MvcTestResult attemptThatIsRejected() {
		return reserve(ana, show.eventId(), seatsBody(show.zoneId()));
	}

	private void spendTheAllowance() {
		for (int attempt = 1; attempt <= 10; attempt++) {
			attemptThatIsRejected();
		}
	}

	@Test
	void tenAttemptsInAMinuteAreNotRateLimited() {
		for (int attempt = 1; attempt <= 10; attempt++) {
			assertThat(attemptThatIsRejected().getResponse().getStatus()).as("attempt %d", attempt).isEqualTo(400);
		}
	}

	@Test
	void theAttemptAfterTenInAMinuteIsRateLimitedEvenIfThePreviousOnesWereRejected() {
		spendTheAllowance();

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 429, "RATE_LIMITED");
	}

	@Test
	void aRateLimitedAttemptTellsTheSecondsUntilTheNextMinuteOfTheClock() {
		spendTheAllowance();

		MvcTestResult limited = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		long expected = 60 - Instant.now().getEpochSecond() % 60;

		String retryAfter = limited.getResponse().getHeader("Retry-After");
		assertThat(retryAfter).isNotNull();
		assertThat(Long.parseLong(retryAfter)).isBetween(1L, 60L).isBetween(expected - 2, expected + 2);
	}

	@Test
	void aRateLimitedAttemptHoldsNothing() {
		spendTheAllowance();

		reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void theLimitIsPerAccountSoAnotherBuyerCanStillReserve() {
		spendTheAllowance();
		Buyer bob = newBuyer();

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	@Test
	void theRateLimitDoesNotApplyToViewingReservations() {
		spendTheAllowance();

		assertThat(myReservations(ana)).hasStatusOk();
	}

}
