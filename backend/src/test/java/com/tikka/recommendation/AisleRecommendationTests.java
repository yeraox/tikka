package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Phase 11, cases 76 to 81: the people of a proposal sit together, never on both sides of an aisle. */
class AisleRecommendationTests extends RecommendationApiTest {

	private static List<Integer> numbers(Proposal proposal) {
		return proposal.seats().stream().map(ProposedSeat::number).sorted().toList();
	}

	// Cases 76 and 77
	@ParameterizedTest
	@ValueSource(ints = { 2, 3, 4 })
	void inARowWithAnAisleInTheMiddleEveryProposalIsOnOneSide(int quantity) {
		SeatedEvent show = seatedEvent(12);
		fixtures.aisleAfter(show.zoneId(), "A", 6);

		List<Proposal> result = proposals(show.eventId(), quantity, "&limit=5");

		assertThat(result).isNotEmpty().allSatisfy(proposal -> {
			assertThat(numbers(proposal)).hasSize(quantity);
			assertThat(numbers(proposal)).satisfiesAnyOf(side -> assertThat(side).allMatch(n -> n <= 6),
					side -> assertThat(side).allMatch(n -> n >= 7));
		});
	}

	// Case 78
	@Test
	void theOnlyTwoFreeSeatsAreNotProposedTogetherAcrossTheAisle() {
		SeatedEvent show = seatedEvent(6);
		fixtures.aisleAfter(show.zoneId(), "A", 3);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(4), show.seat(5)));

		assertThat(proposals(show.eventId(), 2, "&limit=5")).isEmpty();
		assertThat(proposals(show.eventId(), 1, "&limit=5")).hasSize(2);
	}

	// Case 79
	@Test
	void whenTheGroupFitsInNoBlockOfARowAnotherRowIsProposed() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		fixtures.seats(zone, "A", 6);
		fixtures.aisleAfter(zone, "A", 3);
		fixtures.seats(zone, "B", 4);
		fixtures.eventZone(ids[1], zone, "35.00", null);

		List<Proposal> result = proposals(ids[1], 4, "&limit=5");

		assertThat(result).hasSize(1);
		assertThat(result.get(0).seats()).extracting(ProposedSeat::row).containsOnly("B");
	}

	// Case 80
	@Test
	void aRowWithoutAnAisleStillOffersItsCentreFirst() {
		SeatedEvent show = seatedEvent(12);

		assertThat(numbers(proposals(show.eventId(), 2).get(0))).containsExactly(6, 7);
	}

	// Case 81
	@Test
	void anAccessibleSeatAndItsCompanionAcrossAnAisleAreNotProposedTogether() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long[] pair = fixtures.accessibleSeatWithCompanion(zone, "A", 6);
		fixtures.aisleAfter(zone, "A", 6);
		fixtures.eventZone(ids[1], zone, "35.00", null);

		assertThat(proposals(ids[1], 2, "&accessible=true")).isEmpty();
		assertThat(seatGroups(proposals(ids[1], 1, "&accessible=true"))).containsExactly(List.of(pair[0]));
	}

}
