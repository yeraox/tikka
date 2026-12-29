package com.tikka.storefront;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.IntegrationTest;

/** Phase 11, case 8: the catalogue answers in one request with what a card needs. */
class CatalogListTests extends IntegrationTest {

	@Test
	void eachEventComesWithVenueKindLowestPriceAndSaleState() {
		long stadium = fixtures.venue("Estadio Norte");
		fixtures.venueType(stadium, "STADIUM");
		long stand = fixtures.zone(stadium, "Tribuna", "GENERAL");
		long end = fixtures.zone(stadium, "Fondo", "GENERAL");
		long notYet = fixtures.event(stadium, "Final", "APPROVED", Instant.now().plus(20, ChronoUnit.DAYS),
				Instant.now().plus(2, ChronoUnit.DAYS));
		fixtures.eventZone(notYet, stand, "90.00", 100);

		long theatre = fixtures.venue("Teatro Sur");
		fixtures.venueType(theatre, "THEATRE");
		long stalls = fixtures.zone(theatre, "Platea", "SEATED");
		long soldOut = fixtures.approvedEvent(theatre, "Sin butacas", 30);
		fixtures.eventZone(soldOut, stalls, "30.00", null);

		long onSale = fixtures.approvedEvent(stadium, "Derbi", 10);
		fixtures.eventZone(onSale, stand, "80.00", 100);
		fixtures.eventZone(onSale, end, "40.00", 100);

		// closed a while ago: it goes last, and is still listed (case 151)
		Instant closed = Instant.now().minus(3, ChronoUnit.HOURS);
		fixtures.saleWindow(soldOut, closed.minus(2, ChronoUnit.HOURS), closed);

		MvcTestResult list = mvc.get().uri("/api/events").exchange();

		assertThat(list).hasStatusOk();
		assertThat(list).bodyJson().extractingPath("$[0].name").asString().isEqualTo("Derbi");
		assertThat(list).bodyJson().extractingPath("$[0].venue.name").asString().isEqualTo("Estadio Norte");
		assertThat(list).bodyJson().extractingPath("$[0].venue.type").asString().isEqualTo("STADIUM");
		assertThat(list).bodyJson().extractingPath("$[0].minPrice").asNumber().satisfies(n -> assertThat(n.doubleValue()).isEqualTo(40.0));
		assertThat(list).bodyJson().extractingPath("$[0].saleState").asString().isEqualTo("ON_SALE");
		assertThat(list).bodyJson().extractingPath("$[1].name").asString().isEqualTo("Final");
		assertThat(list).bodyJson().extractingPath("$[1].saleState").asString().isEqualTo("NOT_YET");
		assertThat(list).bodyJson().extractingPath("$[2].name").asString().isEqualTo("Sin butacas");
		assertThat(list).bodyJson().extractingPath("$[2].venue.type").asString().isEqualTo("THEATRE");

		fixtures.onSale(soldOut);

		assertThat(mvc.get().uri("/api/events")).bodyJson().extractingPath("$[?(@.name == 'Sin butacas')].saleState").asArray().containsExactly("SOLD_OUT");
	}

}
