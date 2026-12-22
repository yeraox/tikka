package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Case 42: the limit caps the number of proposals and the proposals never share a seat. */
class RecommendationLimitTests extends RecommendationApiTest {

	/** Three rows of two seats, nothing taken: exactly three disjoint groups of 2 exist. */
	private long threeRowsOfTwo() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		fixtures.seats(zone, "A", 2);
		fixtures.seats(zone, "B", 2);
		fixtures.seats(zone, "C", 2);
		fixtures.eventZone(ids[1], zone, "50.00", 6);
		return ids[1];
	}

	@Test
	void neverMoreProposalsThanTheLimit() {
		long event = threeRowsOfTwo();

		assertThat(proposals(event, 2, "&limit=1")).hasSize(1);
		assertThat(proposals(event, 2, "&limit=2")).hasSize(2);
		assertThat(proposals(event, 2, "&limit=3")).hasSize(3);
	}

	@Test
	void theDefaultLimitIsThree() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		for (String row : List.of("A", "B", "C", "D", "E")) {
			fixtures.seats(zone, row, 2);
		}
		fixtures.eventZone(ids[1], zone, "50.00", 10);

		assertThat(proposals(ids[1], 2)).hasSize(3);
		assertThat(proposals(ids[1], 2, "&limit=5")).hasSize(5);
	}

	@Test
	void fewerProposalsThanTheLimitAreReturnedWhenThereAreNoMore() {
		long event = threeRowsOfTwo();

		assertThat(proposals(event, 2, "&limit=5")).hasSize(3);
	}

	@Test
	void proposalsInTheSameRowDoNotShareSeats() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		fixtures.seats(zone, "A", 8);
		fixtures.eventZone(ids[1], zone, "50.00", 8);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(result).hasSizeGreaterThanOrEqualTo(2);
		List<Long> all = allSeatIds(result);
		assertThat(new HashSet<>(all)).as("no seat appears twice in %s", all).hasSameSizeAs(all);
	}

	@Test
	void overlappingWindowsOfARunAreNotBothProposed() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		fixtures.seats(zone, "A", 3);
		fixtures.eventZone(ids[1], zone, "50.00", 3);

		// [1,2] and [2,3] both fit but share seat 2: only one of them can be proposed
		assertThat(proposals(ids[1], 2, "&limit=5")).hasSize(1);
	}

	@Test
	void proposalsOfDifferentZonesAreIndependent() {
		long[] ids = newVenueAndEvent();
		long first = fixtures.zone(ids[0], "First", "SEATED");
		long second = fixtures.zone(ids[0], "Second", "SEATED");
		fixtures.seats(first, "A", 2);
		fixtures.seats(second, "A", 2);
		fixtures.eventZone(ids[1], first, "50.00", 2);
		fixtures.eventZone(ids[1], second, "40.00", 2);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(zoneNames(result)).containsExactly("First", "Second");
	}

	@Test
	void eachGeneralZoneContributesOneProposalAtMost() {
		long[] ids = newVenueAndEvent();
		long floor = fixtures.zone(ids[0], "Floor", "GENERAL");
		long balcony = fixtures.zone(ids[0], "Balcony", "GENERAL");
		fixtures.eventZone(ids[1], floor, "30.00", 100);
		fixtures.eventZone(ids[1], balcony, "20.00", 100);

		List<Proposal> result = proposals(ids[1], 1, "&limit=5");

		assertThat(result).hasSize(2);
		assertThat(result).extracting(Proposal::zoneId).containsExactly(floor, balcony);
	}

}
