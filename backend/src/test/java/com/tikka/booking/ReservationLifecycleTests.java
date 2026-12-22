package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Viewing, listing, extending and releasing reservations (no waiting for expiry here). */
class ReservationLifecycleTests extends BookingApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(5);
		ana = newBuyer();
		bob = newBuyer();
	}

	// ---------------------------------------------------------------- viewing and listing

	@Test
	void viewingMyReservationReturnsWhatCreatingItReturned() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		String id = idOfCreated(created);

		MvcTestResult viewed = view(ana, id);

		assertThat(viewed).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"id": "%s", "eventId": %d, "zoneId": %d, "seatIds": [%d, %d], "quantity": 2, "extended": false}"""
				.formatted(id, show.eventId(), show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(expiresAt(viewed)).isEqualTo(expiresAt(created));
	}

	@Test
	void listingMyReservationsShowsTheActiveOnes() {
		SeatedEvent other = seatedEvent(3);
		String first = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String second = reserved(ana, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));

		MvcTestResult mine = myReservations(ana);

		assertThat(mine).hasStatusOk();
		assertThat(texts(mine, "$[*].id")).containsExactlyInAnyOrder(first, second);
	}

	@Test
	void listingMyReservationsDoesNotShowThoseOfOtherBuyers() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SeatedEvent other = seatedEvent(3);
		String bobs = reserved(bob, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));

		assertThat(texts(myReservations(ana), "$[*].id")).doesNotContain(bobs);
	}

	@Test
	void aReleasedReservationIsNotListed() {
		SeatedEvent other = seatedEvent(3);
		String released = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String kept = reserved(ana, other.eventId(), seatsBody(other.zoneId(), other.seat(0)));
		assertThat(release(ana, released)).hasStatus(204);

		assertThat(texts(myReservations(ana), "$[*].id")).containsExactly(kept);
	}

	@Test
	void aBuyerWithoutReservationsGetsAnEmptyList() {
		assertThat(myReservations(bob)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void viewingAReservationThatDoesNotExistIsNotFound() {
		assertProblem(view(ana, UUID.randomUUID().toString()), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- extending

	@Test
	void extendingAddsTheExtensionTimeOfFiveMinutesToTheExpiry() {
		MvcTestResult created = reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String id = idOfCreated(created);

		MvcTestResult extended = extend(ana, id);

		assertThat(extended).hasStatusOk();
		assertThat(Duration.between(expiresAt(created), expiresAt(extended))).isEqualTo(Duration.ofMinutes(5));
	}

	@Test
	void extendingMarksTheReservationAsExtended() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(extend(ana, id)).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"id\": \"%s\", \"extended\": true, \"quantity\": 1}".formatted(id));
	}

	@Test
	void theExtensionIsKeptWhenTheReservationIsViewedAgain() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		MvcTestResult extended = extend(ana, id);

		MvcTestResult viewed = view(ana, id);

		assertThat(flag(viewed, "$.extended")).isTrue();
		assertThat(expiresAt(viewed)).isEqualTo(expiresAt(extended));
	}

	@Test
	void extendingASecondTimeIsRejected() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(extend(ana, id)).hasStatusOk();

		assertProblem(extend(ana, id), 409, "EXTENSION_ALREADY_USED");
	}

	@Test
	void aRejectedSecondExtensionLeavesTheExpiryUnchanged() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		Instant afterFirstExtension = expiresAt(extend(ana, id));

		extend(ana, id);

		assertThat(expiresAt(view(ana, id))).isEqualTo(afterFirstExtension);
	}

	@Test
	void extendingAReservationThatDoesNotExistIsNotFound() {
		assertProblem(extend(ana, UUID.randomUUID().toString()), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- releasing

	@Test
	void releasingAReservationRespondsWithNoContent() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertThat(release(ana, id)).hasStatus(204);
	}

	@Test
	void releasingAReservationFreesItsSeatsAtOnce() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		release(ana, id);

		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void aBuyerCanReserveTheSeatsAnotherBuyerJustReleased() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(409);

		release(ana, id);

		assertThat(reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1))))
				.hasStatus(201);
	}

	@Test
	void releasingGeneralPlacesGivesThemBackToTheZone() {
		GeneralEvent party = generalEvent(10);
		String id = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		release(ana, id);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	@Test
	void aReleasedReservationCanNoLongerBeViewed() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		release(ana, id);

		assertProblem(view(ana, id), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void aReleasedReservationCanNoLongerBeExtended() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		release(ana, id);

		assertProblem(extend(ana, id), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void aReleasedReservationCanNoLongerBeReleased() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		release(ana, id);

		assertProblem(release(ana, id), 404, "RESERVATION_NOT_FOUND");
	}

	// ---------------------------------------------------------------- somebody else's reservation

	@Test
	void viewingSomebodyElsesReservationIsNotFound() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(view(bob, id), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void extendingSomebodyElsesReservationIsNotFound() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(extend(bob, id), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void extendingSomebodyElsesReservationDoesNotExtendIt() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		extend(bob, id);

		assertThat(flag(view(ana, id), "$.extended")).isFalse();
	}

	@Test
	void releasingSomebodyElsesReservationIsNotFound() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(release(bob, id), 404, "RESERVATION_NOT_FOUND");
	}

	@Test
	void releasingSomebodyElsesReservationDoesNotFreeItsSeats() {
		String id = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		release(bob, id);

		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
		assertThat(view(ana, id)).hasStatusOk();
	}

}
