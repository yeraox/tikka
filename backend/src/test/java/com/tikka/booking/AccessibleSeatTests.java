package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Accessible seats and their companion seats. Row A: [1 accessible][2 companion] [3 accessible][4 companion] 5 6. */
class AccessibleSeatTests extends BookingApiTest {

	private long venue;

	private long zone;

	private long accessible;

	private long companion;

	private long otherAccessible;

	private long otherCompanion;

	private long plain;

	private SeatedEvent show;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		venue = fixtures.venue("Accessible venue");
		zone = fixtures.zone(venue, "Stalls", "SEATED");
		long[] first = fixtures.accessibleSeatWithCompanion(zone, "A", 1);
		long[] second = fixtures.accessibleSeatWithCompanion(zone, "A", 3);
		accessible = first[0];
		companion = first[1];
		otherAccessible = second[0];
		otherCompanion = second[1];
		plain = fixtures.seat(zone, "A", 5);
		show = openSale(venue, zone, new long[] { accessible, companion, otherAccessible, otherCompanion, plain });
		ana = newBuyer();
	}

	// ---------------------------------------------------------------- declaration

	@Test
	void anAccessibleSeatWithoutDeclaringTheNeedIsRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, false, accessible)),
				400, "ACCESSIBILITY_DECLARATION_REQUIRED");
	}

	@Test
	void anAccessibleSeatWithItsCompanionStillNeedsTheDeclaration() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, false, accessible, companion)),
				400, "ACCESSIBILITY_DECLARATION_REQUIRED");
	}

	@Test
	void anAccessibleSeatRejectedForLackOfDeclarationIsNotHeld() {
		reserve(ana, show.eventId(), seatsBody(zone, false, accessible));

		assertThat(heldSeats(show.eventId(), zone)).isEmpty();
	}

	@Test
	void declaringTheNeedIsNotRequiredForAnOrdinarySeat() {
		assertThat(reserve(ana, show.eventId(), seatsBody(zone, false, plain))).hasStatus(201);
	}

	// ---------------------------------------------------------------- accessible seat alone or with companion

	@Test
	void anAccessibleSeatCanBeReservedAloneWhenTheNeedIsDeclared() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(zone, true, accessible));

		assertThat(created).hasStatus(201).bodyJson().isLenientlyEqualTo("""
				{"seatIds": [%d], "quantity": 1}""".formatted(accessible));
		assertThat(heldSeats(show.eventId(), zone)).containsExactly(accessible);
	}

	@Test
	void anAccessibleSeatCanBeReservedTogetherWithItsCompanion() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(zone, true, accessible, companion));

		assertThat(created).hasStatus(201).bodyJson().isLenientlyEqualTo("""
				{"seatIds": [%d, %d], "quantity": 2}""".formatted(accessible, companion));
		assertThat(heldSeats(show.eventId(), zone)).containsExactlyInAnyOrder(accessible, companion);
	}

	@Test
	void anAccessibleSeatWithItsCompanionCountsAsTwoForThePurchaseLimit() {
		fixtures.purchaseLimit(show.eventId(), 1);

		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, true, accessible, companion)),
				409, "PURCHASE_LIMIT_EXCEEDED");
	}

	@Test
	void anAccessibleSeatAloneCountsAsOneForThePurchaseLimit() {
		fixtures.purchaseLimit(show.eventId(), 1);

		assertThat(reserve(ana, show.eventId(), seatsBody(zone, true, accessible))).hasStatus(201);
	}

	// ---------------------------------------------------------------- companion seats

	@Test
	void aCompanionSeatWithoutItsAccessibleSeatIsRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, false, companion)),
				400, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");
	}

	@Test
	void aCompanionSeatWithTheAccessibleSeatOfAnotherPairIsRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, true, accessible, otherCompanion)),
				400, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");
	}

	@Test
	void aCompanionSeatWithAnOrdinarySeatIsRejected() {
		assertProblem(reserve(ana, show.eventId(), seatsBody(zone, true, companion, plain)),
				400, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");
	}

	@Test
	void aRejectedCompanionSeatIsNotHeld() {
		reserve(ana, show.eventId(), seatsBody(zone, false, companion));

		assertThat(heldSeats(show.eventId(), zone)).isEmpty();
	}

}
