package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;

/** Phase 11, cases 1, 2 and 24: only a buyer reserves, pays and opens a purchase session. */
class BuyerOnlyTests extends PaymentApiTest {

	private SeatedEvent show;

	private GeneralEvent party;

	private Buyer ana;

	private Buyer organizer;

	private Buyer admin;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		party = generalEvent(10);
		ana = newBuyer();
		organizer = newAccountWithRole("ORGANIZER");
		admin = newAccountWithRole("ADMIN");
	}

	private MvcTestResult myTickets(Buyer account) {
		return mvc.perform(as(account, mvc.get().uri("/api/tickets")));
	}

	// ---------------------------------------------------------------- case 1

	// Case 1
	@Test
	void anOrganizerCannotReserveAndTheSeatStaysFree() {
		assertProblem(reserve(organizer, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 403, "ACCESS_DENIED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	// Case 1
	@Test
	void anAdministratorCannotReserveAndTheSeatStaysFree() {
		assertProblem(reserve(admin, show.eventId(), seatsBody(show.zoneId(), show.seat(0))), 403, "ACCESS_DENIED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
		assertThat(reserve(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)))).hasStatus(201);
	}

	// Case 1
	@Test
	void anOrganizerOrAdministratorCannotReserveGeneralPlacesAndNoneAreHeld() {
		assertProblem(reserve(organizer, party.eventId(), quantityBody(party.zoneId(), 2)), 403, "ACCESS_DENIED");
		assertProblem(reserve(admin, party.eventId(), quantityBody(party.zoneId(), 2)), 403, "ACCESS_DENIED");

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
	}

	// Case 1
	@Test
	void anOrganizerIsRejectedEvenWithoutOpeningASessionFirst() {
		assertProblem(reserveWithoutCheckout(organizer, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				403, "ACCESS_DENIED");
		assertProblem(reserveWithoutCheckout(admin, show.eventId(), seatsBody(show.zoneId(), show.seat(0))),
				403, "ACCESS_DENIED");

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "FREE");
	}

	// ---------------------------------------------------------------- case 2

	// Case 2
	@Test
	void anOrganizerCannotPayABuyersReservation() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(pay(organizer, reservation, APPROVED_CARD), 403, "ACCESS_DENIED");
		assertProblem(pay(admin, reservation, APPROVED_CARD), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anOrganizerCannotPayAnyReservationEvenOneThatDoesNotExist() {
		assertProblem(pay(organizer, UUID.randomUUID().toString(), APPROVED_CARD), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anOrganizerCannotListMyReservations() {
		assertProblem(myReservations(organizer), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anOrganizerCannotListMyTickets() {
		assertProblem(myTickets(organizer), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anAdministratorCannotListMyReservationsNorMyTickets() {
		assertProblem(myReservations(admin), 403, "ACCESS_DENIED");
		assertProblem(myTickets(admin), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anOrganizerCannotViewExtendOrReleaseAReservation() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(view(organizer, reservation), 403, "ACCESS_DENIED");
		assertProblem(extend(organizer, reservation), 403, "ACCESS_DENIED");
		assertProblem(release(organizer, reservation), 403, "ACCESS_DENIED");
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	// Case 2
	@Test
	void anOrganizerCannotViewAnOrder() {
		assertProblem(order(organizer, UUID.randomUUID().toString()), 403, "ACCESS_DENIED");
		assertProblem(order(admin, UUID.randomUUID().toString()), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void anOrganizerCannotReadTheirPurchaseStatusOfAnEvent() {
		assertProblem(purchaseStatus(organizer, show.eventId()), 403, "ACCESS_DENIED");
		assertProblem(purchaseStatus(admin, show.eventId()), 403, "ACCESS_DENIED");
	}

	// Case 2
	@Test
	void aBuyerStillListsTheirReservationsAndTickets() {
		assertThat(myReservations(ana)).hasStatusOk();
		assertThat(myTickets(ana)).hasStatusOk();
	}

	// ---------------------------------------------------------------- case 24

	// Case 24
	@Test
	void anOrganizerCannotOpenAPurchaseSession() {
		assertProblem(checkout(organizer, show.eventId()), 403, "ACCESS_DENIED");
	}

	// Case 24
	@Test
	void anAdministratorCannotOpenAPurchaseSession() {
		assertProblem(checkout(admin, show.eventId()), 403, "ACCESS_DENIED");
	}

	// Case 24
	@Test
	void aBuyerCanOpenAPurchaseSession() {
		MvcTestResult opened = checkout(ana, show.eventId());

		assertThat(opened.getResponse().getStatus()).isIn(200, 201);
	}

}
