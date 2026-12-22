package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Cases 44 to 46: recommendations follow the real availability on every call, an empty answer is a
 * normal 200 and asking sets nothing aside.
 */
class RecommendationAvailabilityTests extends RecommendationApiTest {

	private long event;

	private long zone;

	private long[] rowA;

	private long[] rowB;

	private Buyer ana;

	private Buyer bob;

	/** One zone priced 50.00, rows A (y 0) and B (y 10) with two centred seats each: A scores 1.0, B scores 0.7 (quality 1, in front 0, centred 1). */
	@BeforeEach
	void arrange() {
		long[] ids = newVenueAndEvent();
		event = ids[1];
		zone = fixtures.zone(ids[0], "Platea", "SEATED");
		rowA = new long[] { fixtures.seat(zone, "A", 1, 4, 0), fixtures.seat(zone, "A", 2, 6, 0) };
		rowB = new long[] { fixtures.seat(zone, "B", 1, 4, 10), fixtures.seat(zone, "B", 2, 6, 10) };
		fixtures.eventZone(event, zone, "50.00", 4);
		ana = newBuyer();
		bob = newBuyer();
	}

	// ---------------------------------------------------------------- case 44

	@Test
	void whenSomeoneTakesTheBestOptionTheNextCallReturnsTheNextBest() {
		assertThat(seatGroups(proposals(event, 2, "&limit=1"))).containsExactly(List.of(rowA[0], rowA[1]));

		reserved(bob, event, seatsBody(zone, rowA));

		List<Proposal> second = proposals(event, 2, "&limit=1");
		assertThat(seatGroups(second)).containsExactly(List.of(rowB[0], rowB[1]));
		assertThat(scores(second)).containsExactly(0.7);
	}

	@Test
	void theTakenOptionIsNotIncludedEvenWithAHigherLimit() {
		reserved(bob, event, seatsBody(zone, rowA));

		List<Proposal> result = proposals(event, 2, "&limit=5");

		assertThat(seatGroups(result)).containsExactly(List.of(rowB[0], rowB[1]));
	}

	@Test
	void whenTheBestOptionIsReleasedItAppearsAgain() {
		String reservation = reserved(bob, event, seatsBody(zone, rowA));
		assertThat(seatGroups(proposals(event, 2, "&limit=1"))).containsExactly(List.of(rowB[0], rowB[1]));

		assertThat(release(bob, reservation)).hasStatus(204);

		assertThat(seatGroups(proposals(event, 2, "&limit=1"))).containsExactly(List.of(rowA[0], rowA[1]));
	}

	@Test
	void aSoldOptionIsNotProposedEither() {
		buySeats(bob, new SeatedEvent(0, event, zone, rowA), 0, 1);

		assertThat(seatGroups(proposals(event, 2, "&limit=1"))).containsExactly(List.of(rowB[0], rowB[1]));
	}

	@Test
	void aSingleSeatTakenFromTheBestGroupRemovesTheWholeGroup() {
		reserved(bob, event, seatsBody(zone, rowA[0]));

		assertThat(seatGroups(proposals(event, 2, "&limit=5"))).containsExactly(List.of(rowB[0], rowB[1]));
	}

	// ---------------------------------------------------------------- case 45

	@Test
	void whenNothingIsPossibleTheAnswerIsAnEmptyListWithOk() {
		reserved(bob, event, seatsBody(zone, rowA));
		reserved(ana, event, seatsBody(zone, rowB));

		var result = recommend(event, "quantity=2");

		assertThat(result).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void aQuantityLargerThanAnyRowGivesAnEmptyListWithOk() {
		fixtures.purchaseLimit(event, 4);

		assertThat(recommend(event, "quantity=3")).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void aZoneWithoutAnySeatsGivesAnEmptyListWithOk() {
		long[] ids = newVenueAndEvent();
		long empty = fixtures.zone(ids[0], "Empty", "SEATED");
		fixtures.eventZone(ids[1], empty, "50.00", 1);

		assertThat(recommend(ids[1], "quantity=1")).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void anEventWithoutZonesGivesAnEmptyListWithOk() {
		long[] ids = newVenueAndEvent();

		assertThat(recommend(ids[1], "quantity=1")).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void accessibleWithNoAccessibleSeatsGivesAnEmptyListWithOk() {
		assertThat(recommend(event, "quantity=1&accessible=true")).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	// ---------------------------------------------------------------- case 46

	@Test
	void askingForRecommendationsSetsNothingAside() {
		Map<Long, String> seatsBefore = seatStatuses(event, zone);

		proposals(event, 2, "&limit=5");
		proposals(event, 1, "&limit=5");

		assertThat(seatStatuses(event, zone)).isEqualTo(seatsBefore);
		assertThat(heldSeats(event, zone)).isEmpty();
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void askingWithASessionDoesNotCreateAReservationEither() {
		var result = mvc.perform(as(ana, mvc.get().uri("/api/events/{id}/recommendations?quantity=2", event)));

		assertThat(result).hasStatusOk();
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().isEqualTo("[]");
		assertThat(heldSeats(event, zone)).isEmpty();
	}

	@Test
	void askingForPlacesOfAGeneralZoneDoesNotChangeItsAvailability() {
		GeneralEvent party = generalEvent(10);

		proposals(party.eventId(), 3);

		assertThat(availablePlaces(party.eventId(), party.zoneId())).isEqualTo(10);
		assertThat(myReservations(ana)).hasStatusOk().bodyJson().isEqualTo("[]");
	}

	@Test
	void theRecommendedSeatsCanStillBeReservedByAnyoneAfterwards() {
		List<Proposal> recommended = proposals(event, 2, "&limit=1");

		var reservation = reserve(bob, event, seatsBody(zone, recommended.get(0).seatIds().stream()
				.mapToLong(Long::longValue).toArray()));

		assertThat(reservation).hasStatus(201);
	}

	@Test
	void theSameRequestTwiceGivesTheSameAnswer() {
		var first = recommend(event, "quantity=2&limit=5");
		var second = recommend(event, "quantity=2&limit=5");

		assertThat(first).hasStatusOk();
		assertThat(second).hasStatusOk();
		assertThat(parse(first)).isNotEmpty();
		assertThat(body(second)).isEqualTo(body(first));
	}

}
