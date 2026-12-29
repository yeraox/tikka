package com.tikka.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;

import com.tikka.IntegrationTest;

class CatalogApiTests extends IntegrationTest {

	@Test
	void anonymousVisitorCanListEvents() {
		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$").asArray().isEmpty();
	}

	@Test
	void onlyApprovedEventsAreListed() {
		long venue = fixtures.venue("Teatro Aurora");
		Instant inTwoWeeks = Instant.now().plus(14, ChronoUnit.DAYS);
		Instant yesterday = Instant.now().minus(1, ChronoUnit.DAYS);
		fixtures.event(venue, "Aprobado", "APPROVED", inTwoWeeks, yesterday);
		fixtures.event(venue, "Borrador", "DRAFT", inTwoWeeks, yesterday);
		fixtures.event(venue, "En revision", "IN_REVIEW", inTwoWeeks, yesterday);
		fixtures.event(venue, "Rechazado", "REJECTED", inTwoWeeks, yesterday);

		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[*].name").asArray().containsExactly("Aprobado");
	}

	@Test
	void pastEventsAreNotListed() {
		long venue = fixtures.venue("Teatro Aurora");
		fixtures.approvedEvent(venue, "Pasado", -3);
		fixtures.approvedEvent(venue, "Futuro", 3);

		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[*].name").asArray().containsExactly("Futuro");
	}

	@Test
	void eventsAreSortedByDateClosestFirst() {
		long venue = fixtures.venue("Teatro Aurora");
		Instant now = Instant.now();
		// their sales open one after another: those already over would go last (case 151)
		fixtures.event(venue, "Lejano", "APPROVED", now.plus(30, ChronoUnit.DAYS), now.plus(3, ChronoUnit.HOURS));
		fixtures.event(venue, "Proximo", "APPROVED", now.plus(2, ChronoUnit.DAYS), now.plus(6, ChronoUnit.HOURS));
		fixtures.event(venue, "Intermedio", "APPROVED", now.plus(10, ChronoUnit.DAYS), now.plus(9, ChronoUnit.HOURS));

		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[*].name").asArray()
				.containsExactly("Proximo", "Intermedio", "Lejano");
	}

	@Test
	void eventWhoseSaleHasNotOpenedIsListedWithItsOpeningDate() {
		long venue = fixtures.venue("Teatro Aurora");
		fixtures.event(venue, "Pronto", "APPROVED",
				Instant.parse("2027-06-01T20:00:00Z"), Instant.parse("2027-03-01T10:00:00Z"));

		assertThat(mvc.get().uri("/api/events"))
				.hasStatusOk()
				.bodyJson().extractingPath("$[0].saleOpensAt").asString().isEqualTo("2027-03-01T10:00:00Z");
	}

	@Test
	void eventDetailShowsVenueAndZonesWithTheirTypeAndPrice() {
		long venue = fixtures.venue("Teatro Aurora");
		long platea = fixtures.zone(venue, "Platea", "SEATED");
		long pista = fixtures.zone(venue, "Pista", "GENERAL");
		long event = fixtures.approvedEvent(venue, "Concierto de Primavera", 20);
		fixtures.eventZone(event, platea, "45.00", null);
		fixtures.eventZone(event, pista, "30.00", 200);

		assertThat(mvc.get().uri("/api/events/{id}", event))
				.hasStatusOk()
				.bodyJson().isLenientlyEqualTo("""
						{"name": "Concierto de Primavera",
						 "venue": {"name": "Teatro Aurora"},
						 "zones": [{"name": "Platea", "type": "SEATED", "price": 45.00},
						           {"name": "Pista", "type": "GENERAL", "price": 30.00}]}""");
	}

	@Test
	void sameZoneCanHaveDifferentPricesInDifferentEvents() {
		long venue = fixtures.venue("Teatro Aurora");
		long platea = fixtures.zone(venue, "Platea", "SEATED");
		long cheap = fixtures.approvedEvent(venue, "Matinal", 5);
		long dear = fixtures.approvedEvent(venue, "Gala", 6);
		fixtures.eventZone(cheap, platea, "20.00", null);
		fixtures.eventZone(dear, platea, "80.00", null);

		assertThat(mvc.get().uri("/api/events/{id}", cheap)).bodyJson()
				.isLenientlyEqualTo("{\"zones\": [{\"name\": \"Platea\", \"price\": 20.00}]}");
		assertThat(mvc.get().uri("/api/events/{id}", dear)).bodyJson()
				.isLenientlyEqualTo("{\"zones\": [{\"name\": \"Platea\", \"price\": 80.00}]}");
	}

	@Test
	void unknownEventIsNotFound() {
		assertThat(mvc.get().uri("/api/events/{id}", 999999)).hasStatus(404);
	}

	@Test
	void eventThatIsNotApprovedIsNotFound() {
		long venue = fixtures.venue("Teatro Aurora");
		long draft = fixtures.event(venue, "Borrador", "DRAFT",
				Instant.now().plus(10, ChronoUnit.DAYS), Instant.now().minus(1, ChronoUnit.DAYS));

		assertThat(mvc.get().uri("/api/events/{id}", draft)).hasStatus(404);
	}

	// Phase 11, case 25: the page draws the plan of the venue from its kind.

	@Test
	void eventDetailSaysTheKindOfVenue() {
		long venue = fixtures.venue("Estadio Municipal");
		fixtures.venueType(venue, "STADIUM");
		long event = fixtures.approvedEvent(venue, "Derbi", 20);

		assertThat(mvc.get().uri("/api/events/{id}", event)).hasStatusOk()
				.bodyJson().extractingPath("$.venue.type").asString().isEqualTo("STADIUM");
	}

}
