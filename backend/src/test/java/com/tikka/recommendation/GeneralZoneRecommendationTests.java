package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Case 41: a general zone gets one proposal, without seats, if the quantity fits in what is left. */
class GeneralZoneRecommendationTests extends RecommendationApiTest {

	private GeneralEvent party;

	@BeforeEach
	void arrange() {
		party = generalEvent(10);
		fixtures.purchaseLimit(party.eventId(), 10);
	}

	@Test
	void aProposalWithoutSeatsIsMadeWhenThePlacesFit() {
		List<Proposal> result = proposals(party.eventId(), 4);

		assertThat(result).hasSize(1);
		Proposal proposal = result.get(0);
		assertThat(proposal.zoneId()).isEqualTo(party.zoneId());
		assertThat(proposal.zoneName()).isEqualTo("Floor");
		assertThat(proposal.quantity()).isEqualTo(4);
		assertThat(proposal.seats()).isEmpty();
		assertThat(proposal.pricePerPlace()).isEqualTo("30.00");
		assertThat(proposal.total()).isEqualTo("120.00");
	}

	/** Single zone: quality 30 / 30 = 1 -> 0.5 * 1 + 0.25 = 0.75. */
	@Test
	void theScoreOfALoneGeneralZoneIsThreeQuarters() {
		assertThat(scores(proposals(party.eventId(), 2))).containsExactly(0.75);
	}

	@Test
	void theSeatsFieldIsAnEmptyArrayNotMissingOrNull() {
		assertThat(recommend(party.eventId(), "quantity=2")).hasStatusOk().bodyJson().extractingPath("$[0].seats")
				.asArray().isEmpty();
	}

	@Test
	void aZoneThatExactlyFitsTheQuantityIsProposed() {
		fixtures.purchaseLimit(party.eventId(), 10);
		Buyer ana = newBuyer();
		Buyer bob = newBuyer();
		buyPlaces(ana, party.eventId(), party.zoneId(), 5);
		reserved(bob, party.eventId(), quantityBody(party.zoneId(), 4));

		assertThat(proposals(party.eventId(), 1)).hasSize(1);
	}

	@Test
	void whatIsReservedAndSoldLeavesNoRoomForTheQuantity() {
		Buyer ana = newBuyer();
		Buyer bob = newBuyer();
		buyPlaces(ana, party.eventId(), party.zoneId(), 5);
		reserved(bob, party.eventId(), quantityBody(party.zoneId(), 4));

		// capacity 10 - held 4 - sold 5 = 1 place left
		assertThat(proposals(party.eventId(), 2)).isEmpty();
		assertThat(proposals(party.eventId(), 1)).hasSize(1);
	}

	@Test
	void soldPlacesAloneCanFillTheZone() {
		Buyer ana = newBuyer();
		buyPlaces(ana, party.eventId(), party.zoneId(), 4);
		buyPlaces(newBuyer(), party.eventId(), party.zoneId(), 4);
		buyPlaces(newBuyer(), party.eventId(), party.zoneId(), 2);

		assertThat(proposals(party.eventId(), 1)).isEmpty();
	}

	@Test
	void reservedPlacesAloneCanFillTheZone() {
		reserved(newBuyer(), party.eventId(), quantityBody(party.zoneId(), 5));
		reserved(newBuyer(), party.eventId(), quantityBody(party.zoneId(), 5));

		assertThat(proposals(party.eventId(), 1)).isEmpty();
	}

	@Test
	void releasedPlacesAreProposedAgain() {
		Buyer ana = newBuyer();
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 8));
		assertThat(proposals(party.eventId(), 3)).isEmpty();

		assertThat(release(ana, reservation)).hasStatus(204);

		assertThat(proposals(party.eventId(), 3)).hasSize(1);
	}

	@Test
	void aGeneralZoneIsProposedOnlyOnceEvenWithAHighLimit() {
		assertThat(proposals(party.eventId(), 1, "&limit=5")).hasSize(1);
	}

	@Test
	void aGeneralZoneIsNotProposedWithAccessible() {
		assertThat(proposals(party.eventId(), 1, "&accessible=true")).isEmpty();
	}

	@Test
	void theCapacityOfAGeneralZoneIsTheEventZoneCapacity() {
		GeneralEvent small = generalEvent(3);

		assertThat(proposals(small.eventId(), 3)).hasSize(1);
		assertProblem(recommend(small.eventId(), "quantity=5"), 400, "VALIDATION_ERROR"); // above the purchase limit (4)
		fixtures.purchaseLimit(small.eventId(), 5);
		assertThat(proposals(small.eventId(), 4)).isEmpty();
	}

	@Test
	void aSeatedZoneAndAGeneralZoneAreBothProposed() {
		long[] ids = newVenueAndEvent();
		long stalls = fixtures.zone(ids[0], "Stalls", "SEATED");
		long floor = fixtures.zone(ids[0], "Floor", "GENERAL");
		fixtures.seats(stalls, "A", 3);
		fixtures.eventZone(ids[1], stalls, "60.00", 3);
		fixtures.eventZone(ids[1], floor, "30.00", 100);

		List<Proposal> result = proposals(ids[1], 2, "&limit=5");

		assertThat(zoneNames(result)).containsExactly("Stalls", "Floor");
		assertThat(result.get(0).seats()).hasSize(2);
		assertThat(result.get(1).seats()).isEmpty();
	}

}
