package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Case 3: "my tickets". */
class MyTicketsTests extends OrderApiTest {

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		ana = newBuyer();
		bob = newBuyer();
	}

	@Test
	void listingTicketsWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(mvc.get().uri("/api/tickets")), 401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void aBuyerWithoutPurchasesHasNoTickets() {
		assertThat(tickets(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void aTicketShowsTheOrderTheEventTheZoneTheRowAndTheNumber() {
		Instant startsAt = Instant.now().plus(20, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		SeatedEvent show = seatedEventStartingAt("Noches de verano", startsAt, 4);
		String orderId = buySeats(ana, show, 0, 1);

		MvcTestResult mine = tickets(ana);

		assertThat(mine).hasStatusOk();
		assertThat(texts(mine, "$[*].orderId")).containsOnly(orderId);
		assertThat(longs(mine, "$[*].eventId")).containsOnly(show.eventId());
		assertThat(texts(mine, "$[*].eventName")).containsOnly("Noches de verano");
		assertThat(texts(mine, "$[*].zoneName")).containsOnly("Stalls");
		assertThat(texts(mine, "$[*].row")).containsOnly("A");
		assertThat(longs(mine, "$[*].number")).containsExactlyInAnyOrder(1L, 2L);
		assertThat(texts(mine, "$[*].startsAt").stream().map(Instant::parse).toList()).containsOnly(startsAt);
	}

	@Test
	void ticketsOfOtherBuyersAreNotShown() {
		SeatedEvent show = seatedEvent(4);
		buySeats(ana, show, 0, 1);
		buySeats(bob, show, 2);

		assertThat(longs(tickets(ana), "$[*].number")).containsExactlyInAnyOrder(1L, 2L);
		assertThat(longs(tickets(bob), "$[*].number")).containsExactly(3L);
	}

	@Test
	void ticketsAreOrderedByTheDateOfTheEvent() {
		Instant now = Instant.now();
		SeatedEvent later = seatedEventStartingAt("Later", now.plus(60, ChronoUnit.DAYS), 3);
		SeatedEvent sooner = seatedEventStartingAt("Sooner", now.plus(10, ChronoUnit.DAYS), 3);
		buySeats(ana, later, 0);
		buySeats(ana, sooner, 0);

		assertThat(texts(tickets(ana), "$[*].eventName")).containsExactly("Sooner", "Later");
	}

	@Test
	void aRefundedOrderTicketsAreNotShown() {
		Instant now = Instant.now();
		SeatedEvent kept = seatedEventStartingAt("Kept", now.plus(10, ChronoUnit.DAYS), 3);
		SeatedEvent refunded = seatedEventStartingAt("Refunded", now.plus(20, ChronoUnit.DAYS), 3);
		buySeats(ana, kept, 0);
		String refundedOrder = buySeats(ana, refunded, 0);

		fixtures.refund(refundedOrder);

		assertThat(texts(tickets(ana), "$[*].eventName")).containsExactly("Kept");
	}

	@Test
	void ticketCodesAreUniqueAcrossBuyersAndOrders() {
		SeatedEvent show = seatedEvent(6);
		GeneralEvent party = generalEvent(10);
		buySeats(ana, show, 0, 1, 2);
		buySeats(bob, show, 3, 4);
		buyPlaces(ana, party, 2);

		List<String> all = new java.util.ArrayList<>(ticketCodes(ana));
		all.addAll(ticketCodes(bob));

		assertThat(all).hasSize(7);
		assertThat(new HashSet<>(all)).hasSize(7);
	}

	@Test
	void aGeneralTicketHasNoRowAndNoNumberAndNamesTheGeneralZone() {
		GeneralEvent party = generalEvent(10);
		buyPlaces(ana, party, 1);

		MvcTestResult mine = tickets(ana);

		assertThat(mine).hasStatusOk();
		assertThat(longs(mine, "$[*].eventId")).containsExactly(party.eventId());
		assertThat(texts(mine, "$[*].zoneName")).containsExactly("Floor");
		assertThat(isNullAt(mine, "$[0].row")).isTrue();
		assertThat(isNullAt(mine, "$[0].number")).isTrue();
	}

	@Test
	void ticketsOfAnOrderThatIsStillPendingAreNotShownYet() {
		SeatedEvent show = seatedEvent(3);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		payAccepted(ana, reservation, SILENT_CARD);

		assertThat(tickets(ana)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
	}

}
