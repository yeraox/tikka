package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Case 38: the budget is a maximum for the TOTAL (price x quantity). A zone whose total equals the
 * budget is kept. Event: Platea 100.00, Gradas 50.00 (both numbered, a row of 2) and Pista 20.00 (general).
 */
class RecommendationBudgetTests extends RecommendationApiTest {

	private long event;

	@BeforeEach
	void arrange() {
		long[] ids = newVenueAndEvent();
		event = ids[1];
		long platea = fixtures.zone(ids[0], "Platea", "SEATED");
		long gradas = fixtures.zone(ids[0], "Gradas", "SEATED");
		long pista = fixtures.zone(ids[0], "Pista", "GENERAL");
		fixtures.seats(platea, "A", 2);
		fixtures.seats(gradas, "A", 2);
		fixtures.eventZone(event, platea, "100.00", 2);
		fixtures.eventZone(event, gradas, "50.00", 2);
		fixtures.eventZone(event, pista, "20.00", 10);
	}

	private List<String> zonesWithin(String budget) {
		return zoneNames(proposals(event, 2, "&limit=5&budget=" + budget));
	}

	@Test
	void withoutABudgetEveryZoneIsConsidered() {
		assertThat(zoneNames(proposals(event, 2, "&limit=5"))).containsExactlyInAnyOrder("Platea", "Gradas", "Pista");
	}

	@Test
	void aZoneWhoseTotalEqualsTheBudgetIsKept() {
		assertThat(zonesWithin("100")).containsExactlyInAnyOrder("Gradas", "Pista");
	}

	@Test
	void theBudgetAcceptsDecimals() {
		assertThat(zonesWithin("100.00")).containsExactlyInAnyOrder("Gradas", "Pista");
		assertThat(zonesWithin("99.99")).containsExactly("Pista");
	}

	@Test
	void zonesWhoseTotalExceedsTheBudgetByAnyAmountAreDiscarded() {
		assertThat(zonesWithin("199.99")).containsExactlyInAnyOrder("Gradas", "Pista");
		assertThat(zonesWithin("200")).containsExactlyInAnyOrder("Platea", "Gradas", "Pista");
	}

	@Test
	void theBudgetIsForTheTotalNotForEachPlace() {
		// 2 places at 50.00 cost 100.00: a budget of 60 would accept the price of one place but not the total
		assertThat(zonesWithin("60")).containsExactly("Pista");
		assertThat(zoneNames(proposals(event, 1, "&limit=5&budget=60")).stream().distinct().toList())
				.containsExactlyInAnyOrder("Gradas", "Pista");
	}

	@Test
	void anExactTotalOfTheCheapestZoneIsKept() {
		assertThat(zonesWithin("40")).containsExactly("Pista");
		assertThat(zonesWithin("40.00")).containsExactly("Pista");
	}

	@Test
	void whenNoZoneFitsTheBudgetTheListIsEmptyWithOk() {
		assertThat(zonesWithin("39.99")).isEmpty();
	}

	@Test
	void theBudgetCombinesWithTheLimit() {
		List<Proposal> result = proposals(event, 2, "&limit=1&budget=100");

		assertThat(result).hasSize(1);
		assertThat(result.get(0).zoneName()).isIn("Gradas", "Pista");
	}

	@Test
	void theTotalOfEveryProposedZoneIsWithinTheBudget() {
		List<Proposal> result = proposals(event, 2, "&limit=5&budget=100");

		assertThat(result).extracting(Proposal::total).containsExactlyInAnyOrder("100.00", "40.00");
	}

}
