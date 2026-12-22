package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Cases 39, 40 and 43: the score and the order. Every expected number is worked out by hand in the
 * comments with the formulas of the spec; nothing is recomputed in the code.
 *
 * <pre>
 * qualityOfZone = zone price / highest price of the event
 * front  = 1 - (group mean y - min y) / (max y - min y)        (1 if the zone has a single y)
 * centre = 1 - |group mean x - central x| / half width         (1 if the zone has a single x)
 *          central x = (min x + max x) / 2, half width = (max x - min x) / 2
 * numbered: 0.5 * quality + 0.3 * front + 0.2 * centre        general: 0.5 * quality + 0.25
 * </pre>
 */
class RecommendationScoringTests extends RecommendationApiTest {

	// ---------------------------------------------------------------- case 39

	/**
	 * Event with three zones, quantity 2. Highest price is 100.00 (Platea).
	 *
	 * <pre>
	 * Platea 100.00 (quality 1.0). Seats (x, y): A1 (0, 0)  A2 (4, 0)  B1 (3, 10)  B2 (7, 10)  C1 (10, 20), held by someone.
	 *   min x = 0, max x = 10 -> central x = 5, half width = 5;  min y = 0, max y = 20  (C1 counts although it is not free)
	 *   group A1+A2: mean x = 2, mean y = 0
	 *     front  = 1 - (0 - 0) / 20       = 1
	 *     centre = 1 - |2 - 5| / 5        = 1 - 0.6 = 0.4
	 *     score  = 0.5 * 1 + 0.3 * 1 + 0.2 * 0.4 = 0.5 + 0.3 + 0.08 = 0.88
	 *   group B1+B2: mean x = 5, mean y = 10
	 *     front  = 1 - (10 - 0) / 20      = 0.5
	 *     centre = 1 - |5 - 5| / 5        = 1
	 *     score  = 0.5 * 1 + 0.3 * 0.5 + 0.2 * 1 = 0.5 + 0.15 + 0.2 = 0.85
	 * Gradas 50.00 (quality 50 / 100 = 0.5). Seats: A1 (0, 0)  A2 (10, 0)
	 *   single y -> front = 1;  min x = 0, max x = 10, mean x = 5 -> centre = 1
	 *   score = 0.5 * 0.5 + 0.3 * 1 + 0.2 * 1 = 0.25 + 0.3 + 0.2 = 0.75
	 * Pista 20.00 general (quality 20 / 100 = 0.2), room for 10
	 *   score = 0.5 * 0.2 + 0.25 = 0.1 + 0.25 = 0.35
	 * Order: 0.88 (Platea A), 0.85 (Platea B), 0.75 (Gradas), 0.35 (Pista)
	 * </pre>
	 */
	private record ThreeZones(long event, long platea, long gradas, long pista, long[] groupA, long[] groupB) {
	}

	private ThreeZones threeZones() {
		long[] ids = newVenueAndEvent();
		long platea = fixtures.zone(ids[0], "Platea", "SEATED");
		long gradas = fixtures.zone(ids[0], "Gradas", "SEATED");
		long pista = fixtures.zone(ids[0], "Pista", "GENERAL");
		long a1 = fixtures.seat(platea, "A", 1, 0, 0);
		long a2 = fixtures.seat(platea, "A", 2, 4, 0);
		long b1 = fixtures.seat(platea, "B", 1, 3, 10);
		long b2 = fixtures.seat(platea, "B", 2, 7, 10);
		long c1 = fixtures.seat(platea, "C", 1, 10, 20);
		fixtures.seat(gradas, "A", 1, 0, 0);
		fixtures.seat(gradas, "A", 2, 10, 0);
		fixtures.eventZone(ids[1], platea, "100.00", 5);
		fixtures.eventZone(ids[1], gradas, "50.00", 2);
		fixtures.eventZone(ids[1], pista, "20.00", 10);
		assertThat(reserve(newBuyer(), ids[1], seatsBody(platea, c1))).hasStatus(201);
		return new ThreeZones(ids[1], platea, gradas, pista, new long[] { a1, a2 }, new long[] { b1, b2 });
	}

	@Test
	void theScoresOfTheThreeZonesMatchTheHandWorkedNumbers() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2, "&limit=5");

		assertThat(scores(result)).containsExactly(0.88, 0.85, 0.75, 0.35);
	}

	@Test
	void theProposalsComeInDescendingOrderOfScoreWithTheirZonesAndSeats() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2, "&limit=5");

		assertThat(zoneNames(result)).containsExactly("Platea", "Platea", "Gradas", "Pista");
		assertThat(result.get(0).seatIds()).containsExactlyInAnyOrder(event.groupA()[0], event.groupA()[1]);
		assertThat(result.get(1).seatIds()).containsExactlyInAnyOrder(event.groupB()[0], event.groupB()[1]);
		assertThat(result.get(3).seats()).isEmpty();
	}

	@Test
	void thePricesAndTotalsOfEachZoneAreReported() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2, "&limit=5");

		assertThat(result).extracting(Proposal::pricePerPlace).containsExactly("100.00", "100.00", "50.00", "20.00");
		assertThat(result).extracting(Proposal::total).containsExactly("200.00", "200.00", "100.00", "40.00");
	}

	@Test
	void theDefaultLimitOfThreeKeepsTheThreeBest() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2);

		assertThat(scores(result)).containsExactly(0.88, 0.85, 0.75);
	}

	@Test
	void aLimitOfOneKeepsOnlyTheBest() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2, "&limit=1");

		assertThat(scores(result)).containsExactly(0.88);
	}

	/**
	 * Single zone priced 40.00 (quality 1.0), seats on one row (single y -> front = 1): A1 (0, 0), A2 (2, 0), A3 (6, 0).
	 * min x = 0, max x = 6 -> central x = 3, half width = 3. Quantity 2:
	 * <pre>
	 *   A2+A3: mean x = 4;  centre = 1 - |4 - 3| / 3 = 1 - 0.3333 = 0.6667;  score = 0.5 + 0.3 + 0.2 * 0.6667 = 0.9333 -> 0.933
	 *   A1+A2: mean x = 1;  centre = 1 - |1 - 3| / 3 = 1 - 0.6667 = 0.3333;  score = 0.5 + 0.3 + 0.2 * 0.3333 = 0.8667 -> 0.867
	 * </pre>
	 * Both share A2: only the best is taken.
	 */
	@Test
	void theScoreIsRoundedToThreeDecimalsAndGroupsSharingASeatAreNotBothProposed() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long a1 = fixtures.seat(zone, "A", 1, 0, 0);
		long a2 = fixtures.seat(zone, "A", 2, 2, 0);
		long a3 = fixtures.seat(zone, "A", 3, 6, 0);
		fixtures.eventZone(ids[1], zone, "40.00", 3);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(0.933);
		assertThat(result.get(0).seatIds()).containsExactlyInAnyOrder(a2, a3).doesNotContain(a1);
	}

	/**
	 * The same single zone with quantity 1 (single seats), quality 1.0, front 1: central x = 3, half width = 3.
	 * <pre>
	 *   A2 (x 2): centre = 1 - |2 - 3| / 3 = 0.6667; score = 0.5 + 0.3 + 0.1333 = 0.9333 -> 0.933
	 *   A3 (x 6): centre = 1 - |6 - 3| / 3 = 0;      score = 0.5 + 0.3 + 0     = 0.8
	 *   A1 (x 0): centre = 1 - |0 - 3| / 3 = 0;      score = 0.8
	 * </pre>
	 * A1 and A3 tie at 0.8: A1 has the lower seat id.
	 */
	@Test
	void singleSeatsAreScoredByTheirOwnPositionAndTiesGoToTheLowestSeatId() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long a1 = fixtures.seat(zone, "A", 1, 0, 0);
		long a2 = fixtures.seat(zone, "A", 2, 2, 0);
		long a3 = fixtures.seat(zone, "A", 3, 6, 0);
		fixtures.eventZone(ids[1], zone, "40.00", 3);

		List<Proposal> result = proposals(ids[1], 1, "&limit=5");

		assertThat(scores(result)).containsExactly(0.933, 0.8, 0.8);
		assertThat(allSeatIds(result)).containsExactly(a2, a1, a3);
	}

	@Test
	void aSingleXInTheZoneMakesTheCentreOne() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		fixtures.seat(zone, "A", 1, 5, 0);
		fixtures.seat(zone, "A", 2, 5, 10);
		fixtures.seat(zone, "B", 1, 5, 20);
		fixtures.seat(zone, "B", 2, 5, 30);
		fixtures.eventZone(ids[1], zone, "10.00", 4);

		// single x -> centre 1; quality 1; y range 0..30
		// group A1+A2: mean y = 5  -> front = 1 - 5 / 30  = 0.8333 -> score = 0.5 + 0.25 + 0.2 = 0.95
		// group B1+B2: mean y = 25 -> front = 1 - 25 / 30 = 0.1667 -> score = 0.5 + 0.05 + 0.2 = 0.75
		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(0.95, 0.75);
	}

	// ---------------------------------------------------------------- case 40

	/**
	 * One zone priced 50.00 (quality 1.0), all rows on the same y (front = 1). Row D has a single far seat that fixes the range.
	 * x range 0..10 -> central x = 5, half width = 5. Quantity 2; rows inserted from the worst to the best.
	 * <pre>
	 *   B (x 0, 2):  mean 1 -> centre = 1 - 4/5 = 0.2 -> 0.5 + 0.3 + 0.04 = 0.84
	 *   C (x 7, 9):  mean 8 -> centre = 1 - 3/5 = 0.4 -> 0.5 + 0.3 + 0.08 = 0.88
	 *   A (x 4, 6):  mean 5 -> centre = 1 - 0/5 = 1   -> 0.5 + 0.3 + 0.2  = 1.0
	 * </pre>
	 */
	@Test
	void theMoreCentredGroupScoresMoreWithTheSamePrice() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long b1 = fixtures.seat(zone, "B", 1, 0, 0);
		long b2 = fixtures.seat(zone, "B", 2, 2, 0);
		long c1 = fixtures.seat(zone, "C", 1, 7, 0);
		long c2 = fixtures.seat(zone, "C", 2, 9, 0);
		long a1 = fixtures.seat(zone, "A", 1, 4, 0);
		long a2 = fixtures.seat(zone, "A", 2, 6, 0);
		fixtures.seat(zone, "D", 1, 10, 0);
		fixtures.eventZone(ids[1], zone, "50.00", 7);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(1.0, 0.88, 0.84);
		assertThat(seatGroups(result)).containsExactly(List.of(a1, a2), List.of(c1, c2), List.of(b1, b2));
	}

	/**
	 * One zone priced 50.00 (quality 1.0), all groups centred (x 4 and 6: central x = 5, half width = 1, centre = 1).
	 * y range 0..20. Rows inserted from the farthest to the nearest. Quantity 2:
	 * <pre>
	 *   A (y 0):  front = 1 - 0/20  = 1    -> 0.5 + 0.3     + 0.2 = 1.0
	 *   B (y 10): front = 1 - 10/20 = 0.5  -> 0.5 + 0.15    + 0.2 = 0.85
	 *   C (y 20): front = 1 - 20/20 = 0    -> 0.5 + 0       + 0.2 = 0.7
	 * </pre>
	 */
	@Test
	void theGroupCloserToTheStageScoresMoreWithTheSamePrice() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long c1 = fixtures.seat(zone, "C", 1, 4, 20);
		long c2 = fixtures.seat(zone, "C", 2, 6, 20);
		long b1 = fixtures.seat(zone, "B", 1, 4, 10);
		long b2 = fixtures.seat(zone, "B", 2, 6, 10);
		long a1 = fixtures.seat(zone, "A", 1, 4, 0);
		long a2 = fixtures.seat(zone, "A", 2, 6, 0);
		fixtures.eventZone(ids[1], zone, "50.00", 6);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(1.0, 0.85, 0.7);
		assertThat(seatGroups(result)).containsExactly(List.of(a1, a2), List.of(b1, b2), List.of(c1, c2));
	}

	@Test
	void aMoreExpensiveZoneScoresMoreWithTheSameGeometry() {
		long[] ids = newVenueAndEvent();
		long cheap = fixtures.zone(ids[0], "Cheap", "SEATED");
		long dear = fixtures.zone(ids[0], "Dear", "SEATED");
		fixtures.seat(cheap, "A", 1, 0, 0);
		fixtures.seat(cheap, "A", 2, 10, 0);
		fixtures.seat(dear, "A", 1, 0, 0);
		fixtures.seat(dear, "A", 2, 10, 0);
		fixtures.eventZone(ids[1], dear, "80.00", 2);
		fixtures.eventZone(ids[1], cheap, "20.00", 2);

		// both zones: front 1, centre 1 -> Dear quality 1.0 -> 1.0;  Cheap quality 20/80 = 0.25 -> 0.125 + 0.3 + 0.2 = 0.625
		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(zoneNames(result)).containsExactly("Dear", "Cheap");
		assertThat(scores(result)).containsExactly(1.0, 0.625);
	}

	@Test
	void theScoresStayBetweenZeroAndOne() {
		ThreeZones event = threeZones();

		List<Proposal> result = proposals(event.event(), 2, "&limit=5");

		assertThat(scores(result)).allSatisfy(score -> assertThat(score).isBetween(0.0, 1.0));
	}

	// ---------------------------------------------------------------- case 43

	@Test
	void aTieBetweenZonesIsWonByTheLowerZoneIdWhateverTheOrderTheyWereOfferedIn() {
		long[] ids = newVenueAndEvent();
		long lower = fixtures.zone(ids[0], "Lower id", "SEATED");
		long higher = fixtures.zone(ids[0], "Higher id", "SEATED");
		fixtures.seat(lower, "A", 1, 0, 0);
		fixtures.seat(lower, "A", 2, 10, 0);
		fixtures.seat(higher, "A", 1, 0, 0);
		fixtures.seat(higher, "A", 2, 10, 0);
		fixtures.eventZone(ids[1], higher, "50.00", 2);
		fixtures.eventZone(ids[1], lower, "50.00", 2);

		// both: quality 1, front 1, centre 1 -> 1.0
		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(1.0, 1.0);
		assertThat(result).extracting(Proposal::zoneId).containsExactly(lower, higher);
		assertThat(proposals(ids[1], 2, "&limit=1")).extracting(Proposal::zoneId).containsExactly(lower);
	}

	@Test
	void theLowerZoneIdWinsATieEvenWhenTheOtherZoneHasTheLowerSeatIds() {
		long[] ids = newVenueAndEvent();
		long lower = fixtures.zone(ids[0], "Lower id", "SEATED");
		long higher = fixtures.zone(ids[0], "Higher id", "SEATED");
		// the seats of the higher zone are created first, so they get the lower seat ids
		fixtures.seat(higher, "A", 1, 0, 0);
		fixtures.seat(higher, "A", 2, 10, 0);
		fixtures.seat(lower, "A", 1, 0, 0);
		fixtures.seat(lower, "A", 2, 10, 0);
		fixtures.eventZone(ids[1], higher, "50.00", 2);
		fixtures.eventZone(ids[1], lower, "50.00", 2);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(1.0, 1.0);
		assertThat(result).extracting(Proposal::zoneId).containsExactly(lower, higher);
	}

	@Test
	void aTieBetweenGeneralZonesIsWonByTheLowerZoneId() {
		long[] ids = newVenueAndEvent();
		long lower = fixtures.zone(ids[0], "Lower id", "GENERAL");
		long higher = fixtures.zone(ids[0], "Higher id", "GENERAL");
		fixtures.eventZone(ids[1], higher, "25.00", 10);
		fixtures.eventZone(ids[1], lower, "25.00", 10);

		// both: quality 1 -> 0.5 + 0.25 = 0.75
		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(0.75, 0.75);
		assertThat(result).extracting(Proposal::zoneId).containsExactly(lower, higher);
	}

	@Test
	void aTieInsideAZoneIsWonByTheGroupWithTheLowestSeatId() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		long b1 = fixtures.seat(zone, "B", 1, 0, 0);
		long b2 = fixtures.seat(zone, "B", 2, 0, 0);
		long a1 = fixtures.seat(zone, "A", 1, 0, 0);
		long a2 = fixtures.seat(zone, "A", 2, 0, 0);
		fixtures.eventZone(ids[1], zone, "50.00", 4);

		// every seat at the same point: front 1, centre 1, quality 1 -> 1.0 for both groups. Row B was created first, so its seats have the lowest ids.
		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(scores(result)).containsExactly(1.0, 1.0);
		assertThat(seatGroups(result)).containsExactly(List.of(b1, b2), List.of(a1, a2));
	}

}
