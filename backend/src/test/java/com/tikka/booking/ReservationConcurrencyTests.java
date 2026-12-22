package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Many buyers at the same instant: nobody gets a seat or a place that somebody else got. */
class ReservationConcurrencyTests extends BookingApiTest {

	@Test
	void whenTwoBuyersAskForOverlappingSeatsExactlyOneGetsHisReservationAndTheOtherGetsNothing() {
		Buyer ana = newBuyer();
		Buyer bob = newBuyer();
		int rounds = 8; // each account may attempt at most 10 reservations per minute
		for (int round = 0; round < rounds; round++) {
			SeatedEvent show = seatedEvent(3);
			long a = show.seat(0);
			long b = show.seat(1);
			long c = show.seat(2);

			List<MvcTestResult> results = performSimultaneously(List.of(
					reserveRequest(ana, show.eventId(), seatsBody(show.zoneId(), a, b)),
					reserveRequest(bob, show.eventId(), seatsBody(show.zoneId(), b, c))));

			assertThat(count(results, 201)).as("round %d winners", round).isEqualTo(1);
			assertThat(count(results, 409)).as("round %d losers", round).isEqualTo(1);
			boolean anaWon = results.get(0).getResponse().getStatus() == 201;
			assertThat(heldSeats(show.eventId(), show.zoneId())).as("round %d held seats", round)
					.containsExactlyInAnyOrder(anaWon ? new Long[] { a, b } : new Long[] { b, c });
			Buyer winner = anaWon ? ana : bob;
			Buyer loser = anaWon ? bob : ana;
			assertThat(myReservations(loser)).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
			// free the winner's reservation so the next round starts clean
			assertThat(release(winner, text(results.get(anaWon ? 0 : 1), "$.id"))).hasStatus(204);
		}
	}

	@Test
	void whenTwentyBuyersAskForTheSameSeatExactlyOneGetsIt() {
		SeatedEvent show = seatedEvent(3);
		List<Buyer> buyers = newBuyers(20);
		List<MockMvcRequestBuilder> requests = new ArrayList<>();
		for (Buyer buyer : buyers) {
			requests.add(reserveRequest(buyer, show.eventId(), seatsBody(show.zoneId(), show.seat(0))));
		}

		List<MvcTestResult> results = performSimultaneously(requests);

		assertThat(count(results, 201)).isEqualTo(1);
		assertThat(count(results, 409)).isEqualTo(19);
		results.stream().filter(result -> result.getResponse().getStatus() == 409)
				.forEach(result -> assertProblem(result, 409, "SEATS_UNAVAILABLE"));
		assertThat(heldSeats(show.eventId(), show.zoneId())).containsExactly(show.seat(0));
	}

	@Test
	void whenFiftyBuyersAskForOnePlaceInAZoneOfTenExactlyTenGetOne() {
		GeneralEvent party = generalEvent(10);
		List<Buyer> buyers = newBuyers(50);
		List<MockMvcRequestBuilder> requests = new ArrayList<>();
		for (Buyer buyer : buyers) {
			requests.add(reserveRequest(buyer, party.eventId(), quantityBody(party.zoneId(), 1)));
		}

		List<MvcTestResult> results = performSimultaneously(requests);

		assertThat(count(results, 201)).isEqualTo(10);
		assertThat(count(results, 409)).isEqualTo(40);
		results.stream().filter(result -> result.getResponse().getStatus() == 409)
				.forEach(result -> assertProblem(result, 409, "ZONE_FULL"));
	}

	@Test
	void afterFiftyBuyersCompeteForTenPlacesNoMoreThanTenAreReservedAndNoneIsLeftFree() {
		GeneralEvent party = generalEvent(10);
		List<Buyer> buyers = newBuyers(50);
		List<MockMvcRequestBuilder> requests = new ArrayList<>();
		for (Buyer buyer : buyers) {
			requests.add(reserveRequest(buyer, party.eventId(), quantityBody(party.zoneId(), 1)));
		}

		performSimultaneously(requests);

		MvcTestResult availability = availability(party.eventId(), party.zoneId());
		assertThat(availability).hasStatusOk();
		assertThat(number(availability, "$.capacity")).isEqualTo(10);
		assertThat(number(availability, "$.available")).isZero();
	}

}
