package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tikka.PaymentApiTest;

/**
 * The sale closes at its own closing time, long before the event starts. SQL only moves the sale window,
 * which stands for the time passing.
 */
class SaleCloseTests extends PaymentApiTest {

	/** Barely closed: a check by day or by hour would not notice. */
	private static final Duration JUST_CLOSED = Duration.ofSeconds(2);

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		party = generalEvent(10);
		ana = newBuyer();
	}

	private void closesAt(long eventId, Instant instant) {
		fixtures.visit(eventId);
		fixtures.saleWindow(eventId, Instant.now().minus(3, ChronoUnit.HOURS), instant);
	}

	private void close(long eventId) {
		closesAt(eventId, Instant.now().minus(JUST_CLOSED));
	}

	private void startsInAYear(long eventId) {
		jdbc.update("UPDATE event SET starts_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().plus(365, ChronoUnit.DAYS)), eventId);
	}

	// ---------------------------------------------------------------- once the sale has closed

	@Test
	void aPurchaseSessionCannotBeOpenedOnceTheSaleHasClosed() {
		close(show.eventId());

		assertProblem(checkout(ana, show.eventId()), 409, "SALE_CLOSED");
	}

	@Test
	void seatsCannotBeReservedAfterTheClosingWithASessionOpenedBefore() {
		assertThat(checkout(ana, show.eventId()).getResponse().getStatus()).isBetween(200, 299);
		close(show.eventId());

		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "SALE_CLOSED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	@Test
	void generalPlacesCannotBeReservedAfterTheClosingWithASessionOpenedBefore() {
		assertThat(checkout(ana, party.eventId()).getResponse().getStatus()).isBetween(200, 299);
		close(party.eventId());

		assertProblem(reserveWithoutCheckout(ana, party.eventId(), quantityBody(party.zoneId(), 2)),
				409, "SALE_CLOSED");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	@Test
	void aFarAwayEventStartDoesNotKeepTheSaleOpen() {
		assertThat(checkout(ana, show.eventId()).getResponse().getStatus()).isBetween(200, 299);
		close(show.eventId());
		startsInAYear(show.eventId());

		assertProblem(checkout(newBuyer(), show.eventId()), 409, "SALE_CLOSED");
		assertProblem(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				409, "SALE_CLOSED");
	}

	// ---------------------------------------------------------------- before the closing

	@Test
	void aSaleClosingInOneMinuteStillSells() {
		saleIsOver(party.eventId());
		closesAt(show.eventId(), Instant.now().plus(1, ChronoUnit.MINUTES));
		assertThat(checkout(ana, show.eventId()).getResponse().getStatus()).isBetween(200, 299);
		assertThat(reserveWithoutCheckout(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0))))
				.hasStatus(201);

		saleIsOver(show.eventId());
		closesAt(party.eventId(), Instant.now().plus(1, ChronoUnit.MINUTES));
		Buyer bob = newBuyer();
		assertThat(checkout(bob, party.eventId()).getResponse().getStatus()).isBetween(200, 299);
		assertThat(reserveWithoutCheckout(bob, party.eventId(), quantityBody(party.zoneId(), 2))).hasStatus(201);
	}

	// ---------------------------------------------------------------- paying after the closing

	@Test
	void seatsReservedBeforeTheClosingCanStillBePaidAfterIt() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		close(show.eventId());

		String orderId = payAndSettle(ana, reservation);

		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(2).doesNotHaveDuplicates();
	}

	@Test
	void generalPlacesReservedBeforeTheClosingCanStillBePaidAfterIt() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		close(party.eventId());

		String orderId = payAndSettle(ana, reservation);

		assertThat(texts(order(ana, orderId), "$.tickets[*].code")).hasSize(3).doesNotHaveDuplicates();
	}

	// ---------------------------------------------------------------- before the sale opens

	@Test
	void aSaleThatHasNotOpenedYetIsNotOpenRatherThanClosed() {
		SeatedEvent upcoming = seatedEventWithSaleOpeningAt(3, Instant.now().plus(2, ChronoUnit.DAYS));

		assertProblem(checkout(ana, upcoming.eventId()), 409, "SALE_NOT_OPEN");
		assertProblem(reserveWithoutCheckout(ana, upcoming.eventId(), seatsBody(upcoming.zoneId(), upcoming.seat(0))),
				409, "SALE_NOT_OPEN");
	}

}
