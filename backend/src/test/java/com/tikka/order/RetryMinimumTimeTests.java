package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Case 13, the minimum time: a short reservation (4 s) with a minimum of 30 s after the first
 * rejection. Only "far from the minimum" and "well past the original expiry" are asserted.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION, "tikka.reservation.duration=PT4S", "tikka.payment.min-retry-time=PT30S" })
class RetryMinimumTimeTests extends OrderApiTest {

	private static final Duration CLEARLY_EXPIRED = Duration.ofMillis(800);

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(4);
		ana = newBuyer();
	}

	@Test
	void afterTheFirstRejectionTheReservationGetsAtLeastTheMinimumTimeEvenIfLessWasLeft() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		Instant beforePaying = Instant.now();
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		Instant newExpiry = expiresAt(view(ana, reservation));

		assertThat(newExpiry).isAfter(beforePaying.plus(Duration.ofSeconds(25)));
		assertThat(newExpiry).isBefore(beforePaying.plus(Duration.ofSeconds(90)));
	}

	@Test
	void theReservationSurvivesItsOriginalExpiryAfterTheFirstRejection() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		MvcTestResult viewed = view(ana, reservation);
		assertThat(viewed).hasStatusOk();
		assertThat(text(viewed, "$.status")).isEqualTo("HELD");
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	@Test
	void theRetryCanBePaidAfterTheOriginalExpiry() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String reservation = idOfCreated(created);
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		waitUntilAfter(expiresAt(created), CLEARLY_EXPIRED);

		MvcTestResult retry = pay(ana, reservation, APPROVED_CARD);

		assertThat(retry).hasStatus(202);
		assertThat(number(retry, "$.attempt")).isEqualTo(2);
		awaitStatus(ana, text(retry, "$.id"), "PAID");
	}

}
