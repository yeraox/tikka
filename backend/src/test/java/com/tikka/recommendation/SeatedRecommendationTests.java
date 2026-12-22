package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 33 to 37: what a proposal for a numbered zone is made of. */
class SeatedRecommendationTests extends RecommendationApiTest {

	/** An event with one numbered zone "Platea" at 35.00. */
	private record Platea(long venue, long event, long zone) {
	}

	private Platea platea() {
		long[] ids = newVenueAndEvent();
		long zone = fixtures.zone(ids[0], "Platea", "SEATED");
		return new Platea(ids[0], ids[1], zone);
	}

	private void offer(Platea platea, int seatCount) {
		fixtures.eventZone(platea.event(), platea.zone(), "35.00", seatCount);
	}

	// ---------------------------------------------------------------- case 33

	@Test
	void aProposalHasTheRequestedNumberOfSeatsOfTheSameRowWithConsecutiveNumbers() {
		Platea platea = platea();
		long b5 = fixtures.seat(platea.zone(), "B", 5);
		long b6 = fixtures.seat(platea.zone(), "B", 6);
		offer(platea, 2);

		List<Proposal> result = proposals(platea.event(), 2);

		assertThat(result).hasSize(1);
		Proposal proposal = result.get(0);
		assertThat(proposal.zoneId()).isEqualTo(platea.zone());
		assertThat(proposal.zoneName()).isEqualTo("Platea");
		assertThat(proposal.quantity()).isEqualTo(2);
		assertThat(proposal.seats()).containsExactly(new ProposedSeat(b5, "B", 5), new ProposedSeat(b6, "B", 6));
	}

	@Test
	void aProposalCarriesThePricePerPlaceAndTheTotalAsDecimalStrings() {
		Platea platea = platea();
		fixtures.seats(platea.zone(), "A", 3);
		offer(platea, 3);

		Proposal proposal = proposals(platea.event(), 3).get(0);

		assertThat(proposal.pricePerPlace()).isEqualTo("35.00");
		assertThat(proposal.total()).isEqualTo("105.00");
	}

	@Test
	void everyProposalIsASetOfConsecutiveSeatsOfOneRowEvenWhenThereAreSeveralRows() {
		Platea platea = platea();
		fixtures.seats(platea.zone(), "A", 5);
		fixtures.seats(platea.zone(), "B", 5);
		fixtures.seats(platea.zone(), "C", 5);
		offer(platea, 15);

		List<Proposal> result = proposals(platea.event(), 3, "&limit=5");

		assertThat(result).isNotEmpty();
		for (Proposal proposal : result) {
			assertThat(proposal.seats()).hasSize(3);
			assertThat(proposal.seats().stream().map(ProposedSeat::row).distinct()).hasSize(1);
			List<Integer> numbers = proposal.seats().stream().map(ProposedSeat::number).sorted().toList();
			assertThat(numbers.get(2) - numbers.get(0)).as("consecutive numbers %s", numbers).isEqualTo(2);
			assertThat(numbers.get(1) - numbers.get(0)).isEqualTo(1);
		}
	}

	@Test
	void theSeatsOfAProposalAreReportedWithTheirIdRowAndNumber() {
		Platea platea = platea();
		long a1 = fixtures.seat(platea.zone(), "A", 1);
		offer(platea, 1);

		MvcTestResult result = recommend(platea.event(), "quantity=1");

		assertThat(result).hasStatusOk().bodyJson().extractingPath("$[0].seats[0]")
				.asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
				.containsEntry("id", (int) a1).containsEntry("row", "A").containsEntry("number", 1);
	}

	@Test
	void theQuantityOfTheProposalIsTheRequestedOne() {
		Platea platea = platea();
		fixtures.seats(platea.zone(), "A", 4);
		offer(platea, 4);

		assertThat(proposals(platea.event(), 4)).extracting(Proposal::quantity).containsExactly(4);
		assertThat(proposals(platea.event(), 1, "&limit=1")).extracting(Proposal::quantity).containsExactly(1);
	}

	@Test
	void aRowTooShortForTheQuantityIsNotProposed() {
		Platea platea = platea();
		fixtures.seats(platea.zone(), "A", 2);
		offer(platea, 2);

		assertThat(proposals(platea.event(), 3)).isEmpty();
	}

	@Test
	void freeSeatsOfDifferentRowsAreNeverGroupedTogether() {
		Platea platea = platea();
		fixtures.seat(platea.zone(), "A", 1);
		fixtures.seat(platea.zone(), "B", 2);
		offer(platea, 2);

		assertThat(proposals(platea.event(), 2)).isEmpty();
	}

	// ---------------------------------------------------------------- case 34

	@Test
	void reservedAndSoldSeatsAreNeverProposed() {
		SeatedEvent show = seatedEvent(6);
		Buyer ana = newBuyer();
		Buyer bob = newBuyer();
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1), show.seat(2)));
		buySeats(bob, show, 4);

		List<Proposal> result = proposals(show.eventId(), 1, "&limit=5");

		assertThat(allSeatIds(result)).containsExactlyInAnyOrder(show.seat(0), show.seat(3), show.seat(5));
	}

	@Test
	void seatsHeldByMeAreNotProposedToMeEither() {
		SeatedEvent show = seatedEvent(3);
		Buyer ana = newBuyer();
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		MvcTestResult result = mvc.perform(as(ana, mvc.get()
				.uri("/api/events/{id}/recommendations?quantity=1&limit=5", show.eventId())));

		assertThat(allSeatIds(parse(result))).containsExactlyInAnyOrder(show.seat(1), show.seat(2));
	}

	@Test
	void seatsOfOtherEventsReservationsDoNotCount() {
		SeatedEvent show = seatedEvent(3);
		SeatedEvent sibling = anotherEventInTheSameVenue(show);
		reserved(newBuyer(), sibling.eventId(), seatsBody(sibling.zoneId(), show.seat(0)));

		List<Proposal> result = proposals(show.eventId(), 1, "&limit=5");

		assertThat(allSeatIds(result)).containsExactlyInAnyOrder(show.seat(0), show.seat(1), show.seat(2));
	}

	@Test
	void aRowWholeHeldOrSoldYieldsNothing() {
		SeatedEvent show = seatedEvent(2);
		buySeats(newBuyer(), show, 0);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(1)));

		assertThat(proposals(show.eventId(), 1)).isEmpty();
	}

	// ---------------------------------------------------------------- case 35

	@Test
	void aRowWhoseFreeSeatsAreNotConsecutiveIsNotProposed() {
		SeatedEvent show = seatedEvent(5);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(2)));

		assertThat(proposals(show.eventId(), 3, "&limit=5")).isEmpty();
	}

	@Test
	void theConsecutiveRunsOfAFragmentedRowAreProposedSeparately() {
		SeatedEvent show = seatedEvent(5);
		reserved(newBuyer(), show.eventId(), seatsBody(show.zoneId(), show.seat(2)));

		List<Proposal> result = proposals(show.eventId(), 2, "&limit=5");

		assertThat(seatGroups(result)).containsExactlyInAnyOrder(List.of(show.seat(0), show.seat(1)),
				List.of(show.seat(3), show.seat(4)));
	}

	@Test
	void aGapInTheNumbersBreaksTheRunEvenIfAllSeatsAreFree() {
		Platea platea = platea();
		fixtures.seat(platea.zone(), "A", 1);
		fixtures.seat(platea.zone(), "A", 2);
		fixtures.seat(platea.zone(), "A", 4);
		fixtures.seat(platea.zone(), "A", 5);
		offer(platea, 4);

		assertThat(proposals(platea.event(), 3, "&limit=5")).isEmpty();
		assertThat(proposals(platea.event(), 2, "&limit=5")).hasSize(2);
	}

	// ---------------------------------------------------------------- case 36

	@Test
	void withoutAccessibleNoAccessibleSeatNorCompanionIsProposed() {
		Platea platea = platea();
		long[] pair = fixtures.accessibleSeatWithCompanion(platea.zone(), "A", 1);
		long a3 = fixtures.seat(platea.zone(), "A", 3);
		long a4 = fixtures.seat(platea.zone(), "A", 4);
		offer(platea, 4);

		List<Proposal> one = proposals(platea.event(), 1, "&limit=5&accessible=false");
		List<Proposal> two = proposals(platea.event(), 2, "&limit=5&accessible=false");

		assertThat(allSeatIds(one)).containsExactlyInAnyOrder(a3, a4);
		assertThat(allSeatIds(one)).doesNotContain(pair[0], pair[1]);
		assertThat(seatGroups(two)).containsExactly(List.of(a3, a4));
	}

	@Test
	void leavingAccessibleOutMeansFalse() {
		Platea platea = platea();
		long[] pair = fixtures.accessibleSeatWithCompanion(platea.zone(), "A", 1);
		long a3 = fixtures.seat(platea.zone(), "A", 3);
		offer(platea, 3);

		List<Proposal> result = proposals(platea.event(), 1, "&limit=5");

		assertThat(allSeatIds(result)).containsExactly(a3).doesNotContain(pair[0], pair[1]);
	}

	@Test
	void aRunThatWouldNeedToCrossAnAccessibleSeatIsNotProposedWhenAccessibleIsFalse() {
		Platea platea = platea();
		fixtures.seat(platea.zone(), "A", 1);
		fixtures.accessibleSeat(platea.zone(), "A", 2);
		fixtures.seat(platea.zone(), "A", 3);
		offer(platea, 3);

		assertThat(proposals(platea.event(), 2, "&limit=5&accessible=false")).isEmpty();
	}

	// ---------------------------------------------------------------- case 37

	/** Row A: accessible 1 with its companion 2, plain 3 to 5. Row B: accessible 1 alone. Returns the ids. */
	private record Mixed(Platea platea, long accessible, long companion, long[] plain, long loneAccessible) {
	}

	private Mixed mixed() {
		Platea platea = platea();
		long[] pair = fixtures.accessibleSeatWithCompanion(platea.zone(), "A", 1);
		long[] plain = { fixtures.seat(platea.zone(), "A", 3), fixtures.seat(platea.zone(), "A", 4),
				fixtures.seat(platea.zone(), "A", 5) };
		long lone = fixtures.accessibleSeat(platea.zone(), "B", 1);
		offer(platea, 6);
		return new Mixed(platea, pair[0], pair[1], plain, lone);
	}

	@Test
	void accessibleWithOnePlaceProposesAnAccessibleSeatAndNeverACompanionAlone() {
		Mixed m = mixed();

		List<Proposal> result = proposals(m.platea().event(), 1, "&limit=5&accessible=true");

		assertThat(allSeatIds(result)).containsExactlyInAnyOrder(m.accessible(), m.loneAccessible());
		assertThat(allSeatIds(result)).doesNotContain(m.companion());
	}

	@Test
	void accessibleWithTwoPlacesProposesTheAccessibleSeatWithItsCompanion() {
		Mixed m = mixed();

		List<Proposal> result = proposals(m.platea().event(), 2, "&limit=5&accessible=true");

		assertThat(seatGroups(result)).containsExactly(List.of(m.accessible(), m.companion()).stream().sorted().toList());
	}

	/**
	 * Row A: accessible 1 with its companion 2, then accessible 3 and 4 without companions. The group
	 * 2-3 is consecutive and has an accessible seat, but 2 is a companion without its accessible seat
	 * (1), and it would be the best centred one: it must never be proposed.
	 */
	@Test
	void aGroupWithACompanionButWithoutItsAccessibleSeatIsNeverProposed() {
		Platea platea = platea();
		long[] pair = fixtures.accessibleSeatWithCompanion(platea.zone(), "A", 1);
		long three = fixtures.accessibleSeat(platea.zone(), "A", 3);
		long four = fixtures.accessibleSeat(platea.zone(), "A", 4);
		offer(platea, 4);

		List<Proposal> result = proposals(platea.event(), 2, "&limit=5&accessible=true");

		assertThat(seatGroups(result)).containsExactlyInAnyOrder(
				List.of(pair[0], pair[1]).stream().sorted().toList(), List.of(three, four));
	}

	@Test
	void accessibleNeverMixesInPlainSeats() {
		Mixed m = mixed();

		assertThat(proposals(m.platea().event(), 3, "&limit=5&accessible=true")).isEmpty();
	}

	@Test
	void aCompanionWhoseAccessibleSeatIsTakenIsNotProposedAlone() {
		Mixed m = mixed();
		Buyer ana = newBuyer();
		assertThat(reserve(ana, m.platea().event(),
				seatsBody(m.platea().zone(), true, m.accessible()))).hasStatus(201);

		List<Proposal> one = proposals(m.platea().event(), 1, "&limit=5&accessible=true");
		List<Proposal> two = proposals(m.platea().event(), 2, "&limit=5&accessible=true");

		assertThat(allSeatIds(one)).containsExactly(m.loneAccessible());
		assertThat(two).isEmpty();
	}

	@Test
	void anAccessibleSeatTogetherWithItsCompanionBothTakenIsNotProposedInAnyWay() {
		Mixed m = mixed();
		assertThat(reserve(newBuyer(), m.platea().event(),
				seatsBody(m.platea().zone(), true, m.accessible(), m.companion()))).hasStatus(201);

		assertThat(proposals(m.platea().event(), 2, "&limit=5&accessible=true")).isEmpty();
		assertThat(allSeatIds(proposals(m.platea().event(), 1, "&limit=5&accessible=true")))
				.containsExactly(m.loneAccessible());
	}

	@Test
	void accessibleNeverProposesAGeneralZone() {
		long[] ids = newVenueAndEvent();
		long floor = fixtures.zone(ids[0], "Pista", "GENERAL");
		fixtures.eventZone(ids[1], floor, "20.00", 50);

		assertThat(proposals(ids[1], 1, "&accessible=true")).isEmpty();
		assertThat(proposals(ids[1], 1, "&accessible=false")).hasSize(1);
	}

	@Test
	void withoutAccessibleTheMixedZoneOffersOnlyThePlainSeats() {
		Mixed m = mixed();

		List<Proposal> result = proposals(m.platea().event(), 3, "&limit=5&accessible=false");

		assertThat(seatGroups(result)).containsExactly(List.of(m.plain()[0], m.plain()[1], m.plain()[2]));
	}

}
