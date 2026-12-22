package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Cases 25 and 26, plus the card limit under simultaneous payments. Each buyer runs the whole flow
 * on their own thread (own account, reserve, pay with an approving card, wait for the final
 * status), all released at once. The invariants are read afterwards from the public API.
 */
class ConcurrentPaymentTests extends OrderApiTest {

	/** What one buyer's flow ended with. */
	private record Flow(Buyer buyer, int reservationStatus, String orderStatus) {

		boolean reserved() {
			return reservationStatus == 201;
		}

	}

	private List<Flow> runFlows(List<Buyer> buyers, Function<Buyer, MockMvcRequestBuilder> reservation) {
		ExecutorService pool = Executors.newFixedThreadPool(buyers.size());
		CountDownLatch ready = new CountDownLatch(buyers.size());
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Flow>> pending = new ArrayList<>();
			for (Buyer buyer : buyers) {
				MockMvcRequestBuilder request = reservation.apply(buyer);
				Callable<Flow> flow = () -> {
					ready.countDown();
					start.await();
					MvcTestResult reserved = mvc.perform(request);
					if (reserved.getResponse().getStatus() != 201) {
						return new Flow(buyer, reserved.getResponse().getStatus(), null);
					}
					MvcTestResult paid = pay(buyer, text(reserved, "$.id"), cardOf(buyer));
					if (paid.getResponse().getStatus() != 202) {
						return new Flow(buyer, 201, "PAY_" + paid.getResponse().getStatus());
					}
					MvcTestResult settled = awaitStatus(buyer, text(paid, "$.id"), "PAID", "FAILED", "EXPIRED");
					return new Flow(buyer, 201, text(settled, "$.status"));
				};
				pending.add(pool.submit(flow));
			}
			ready.await();
			start.countDown();
			List<Flow> flows = new ArrayList<>();
			for (Future<Flow> flow : pending) {
				flows.add(flow.get(120, TimeUnit.SECONDS));
			}
			return flows;
		}
		catch (Exception e) {
			throw new IllegalStateException("the concurrent flows failed", e);
		}
		finally {
			pool.shutdownNow();
		}
	}

	private int totalTickets(List<Buyer> buyers) {
		return buyers.stream().mapToInt(buyer -> ticketCodes(buyer).size()).sum();
	}

	// ---------------------------------------------------------------- case 25

	@Test
	void thirtyBuyersPayingForTenPlacesOfAGeneralZoneIssueExactlyTenTickets() {
		GeneralEvent party = generalEvent(10);
		List<Buyer> buyers = newBuyers(30);

		List<Flow> flows = runFlows(buyers,
				buyer -> reserveRequest(buyer, party.eventId(), quantityBody(party.zoneId(), 1)));

		assertThat(totalTickets(buyers)).isEqualTo(10);
		assertThat(availablePlaces(party.eventId(), party.zoneId())).isZero();
		assertThat(flows).allSatisfy(flow -> assertThat(flow.reservationStatus()).isIn(201, 409));
	}

	@Test
	void everyBuyerWhoGotAPlaceEndsWithPaidAndExactlyOneTicketAndTheOthersWithNone() {
		GeneralEvent party = generalEvent(10);
		List<Buyer> buyers = newBuyers(30);

		List<Flow> flows = runFlows(buyers,
				buyer -> reserveRequest(buyer, party.eventId(), quantityBody(party.zoneId(), 1)));

		assertThat(flows.stream().filter(Flow::reserved).count()).isEqualTo(10);
		for (Flow flow : flows) {
			assertThat(ticketCodes(flow.buyer())).hasSize(flow.reserved() ? 1 : 0);
			if (flow.reserved()) {
				assertThat(flow.orderStatus()).isEqualTo("PAID");
			}
		}
	}

	@Test
	void theTenTicketsOfAFullGeneralZoneHaveDifferentCodes() {
		GeneralEvent party = generalEvent(10);
		List<Buyer> buyers = newBuyers(30);
		runFlows(buyers, buyer -> reserveRequest(buyer, party.eventId(), quantityBody(party.zoneId(), 1)));

		List<String> codes = new ArrayList<>();
		buyers.forEach(buyer -> codes.addAll(ticketCodes(buyer)));

		assertThat(codes).hasSize(10);
		assertThat(new HashSet<>(codes)).hasSize(10);
	}

	// ---------------------------------------------------------------- case 26

	@Test
	void twentyBuyersPayingForTheSameSeatIssueExactlyOneTicket() {
		SeatedEvent show = seatedEvent(3);
		List<Buyer> buyers = newBuyers(20);

		List<Flow> flows = runFlows(buyers,
				buyer -> reserveRequest(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(0))));

		assertThat(totalTickets(buyers)).isEqualTo(1);
		assertThat(flows.stream().filter(Flow::reserved).count()).isEqualTo(1);
		assertThat(flows).filteredOn(Flow::reserved).allSatisfy(flow -> assertThat(flow.orderStatus()).isEqualTo("PAID"));
	}

	@Test
	void theSeatWonByOneOfTwentyBuyersIsSoldAndTheOthersStayFree() {
		SeatedEvent show = seatedEvent(3);
		List<Buyer> buyers = newBuyers(20);
		runFlows(buyers, buyer -> reserveRequest(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(0))));

		assertThat(seatStatuses(show.eventId(), show.zoneId())).containsEntry(show.seat(0), "SOLD")
				.containsEntry(show.seat(1), "FREE").containsEntry(show.seat(2), "FREE");
		assertThat(availablePlaces(show.eventId(), show.zoneId())).isEqualTo(2);
	}

	@Test
	void buyersCompetingForOverlappingPairsOfSeatsLeaveNoSeatSoldTwice() {
		SeatedEvent show = seatedEvent(4);
		List<Buyer> buyers = newBuyers(12);

		runFlows(buyers, buyer -> {
			int first = buyers.indexOf(buyer) % 3; // pairs (0,1), (1,2), (2,3)
			return reserveRequest(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(first), show.seat(first + 1)));
		});

		int tickets = totalTickets(buyers);
		long sold = seatStatuses(show.eventId(), show.zoneId()).values().stream().filter("SOLD"::equals).count();
		assertThat(tickets).isEqualTo((int) sold);
		assertThat(tickets).isIn(2, 4);
	}

	// ---------------------------------------------------------------- the card limit under simultaneous payments

	@Test
	void fourAccountsPayingAtOnceWithTheSameCardAreHeldToTheCardLimit() {
		SeatedEvent show = seatedEvent(4);
		fixtures.purchaseLimit(show.eventId(), 2);
		List<Buyer> buyers = newBuyers(4);
		List<String> reservations = new ArrayList<>();
		for (int i = 0; i < buyers.size(); i++) {
			reservations.add(reserved(buyers.get(i), show.eventId(), seatsBody(show.zoneId(), show.seat(i))));
		}
		List<MockMvcRequestBuilder> payments = new ArrayList<>();
		for (int i = 0; i < buyers.size(); i++) {
			payments.add(payRequest(buyers.get(i), reservations.get(i), APPROVED_CARD));
		}

		List<MvcTestResult> results = performSimultaneously(payments);

		assertThat(count(results, 202)).isEqualTo(2);
		assertThat(count(results, 409)).isEqualTo(2);
		results.stream().filter(result -> result.getResponse().getStatus() == 409)
				.forEach(result -> assertProblem(result, 409, "CARD_LIMIT_EXCEEDED"));
		for (int i = 0; i < results.size(); i++) {
			if (results.get(i).getResponse().getStatus() == 202) {
				awaitStatus(buyers.get(i), text(results.get(i), "$.id"), "PAID");
			}
		}
		assertThat(totalTickets(buyers)).isEqualTo(2);
	}

}
