package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("demo")
class DemoDataTests extends IntegrationTest {

	@Autowired
	private DemoData demoData;

	@Test
	void demoDataProvidesApprovedEventsAndAccountsThatCanLogIn() {
		demoData.load();

		assertThat(mvc.get().uri("/api/events")).hasStatusOk()
				.bodyJson().extractingPath("$.length()").asNumber().satisfies(count -> assertThat(count.intValue()).isGreaterThanOrEqualTo(5));
		assertThat(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"buyer@tikka.test\", \"password\": \"demo-password\"}"))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("{\"role\": \"BUYER\"}");
		assertThat(withCsrf(mvc.post().uri("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"admin@tikka.test\", \"password\": \"demo-password\"}"))
				.hasStatusOk().bodyJson().isLenientlyEqualTo("{\"role\": \"ADMIN\"}");
	}

	@Test
	void loadingTheDemoDataTwiceDoesNotDuplicateIt() {
		demoData.load();
		int events = jdbc.queryForObject("SELECT count(*) FROM event", Integer.class);

		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM event", Integer.class)).isEqualTo(events);
	}

	// Phase 5, case 31. The demo data is the one place where the result is checked in the database:
	// there is no API that lists the seats of every zone.

	// Phase 11, case 126: something to try the change of date with. Every function has the prices of the first one.
	@Test
	void theDemoHasAnEventWithSeveralDatesAllWithTheSameZones() {
		demoData.load();

		var zones = jdbc.queryForList("""
				SELECT count(z.zone_id) FROM event e LEFT JOIN event_zone z ON z.event_id = e.id
				WHERE e.name = 'El jardín de las luces' GROUP BY e.id""", Integer.class);

		assertThat(zones).hasSize(3).doesNotContain(0);
		assertThat(zones.stream().distinct()).hasSize(1);
	}

	@Test
	void everyNumberedZoneOfTheDemoDataHasSeats() {
		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM zone WHERE type = 'SEATED'", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM zone z
				WHERE z.type = 'SEATED' AND NOT EXISTS (SELECT 1 FROM seat s WHERE s.zone_id = z.id)""",
				Integer.class)).isZero();
	}

	@Test
	void generalZonesOfTheDemoDataHaveNoSeats() {
		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM zone WHERE type = 'GENERAL'", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM seat", Integer.class)).isPositive();

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM seat s JOIN zone z ON z.id = s.zone_id WHERE z.type = 'GENERAL'""",
				Integer.class)).isZero();
	}

	@Test
	void everyNumberedZoneOfTheDemoDataHasTwoAccessibleSeatsEachWithAContiguousCompanion() {
		demoData.load();

		var zones = jdbc.queryForList("SELECT id FROM zone WHERE type = 'SEATED'", Long.class);
		assertThat(zones).isNotEmpty();
		for (long zone : zones) {
			assertThat(jdbc.queryForObject(
					"SELECT count(*) FROM seat WHERE zone_id = ? AND accessible", Integer.class, zone))
					.as("accessible seats of zone %d", zone).isEqualTo(2);
			assertThat(jdbc.queryForObject("""
					SELECT count(*) FROM seat a JOIN seat c ON c.id = a.companion_seat_id
					WHERE a.zone_id = ? AND a.accessible
					  AND c.zone_id = a.zone_id AND c.row_label = a.row_label AND abs(c.number - a.number) = 1""",
					Integer.class, zone))
					.as("accessible seats with a contiguous companion in zone %d", zone).isEqualTo(2);
		}
	}

	// Phase 11, case 83
	@Test
	void everyRowOfTheDemoDataHasAnAisleAndNoneSeparatesAnAccessibleSeatFromItsCompanion() {
		demoData.load();

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM (SELECT 1 FROM seat GROUP BY zone_id, row_label HAVING count(DISTINCT block) <> 2) r""",
				Integer.class)).as("rows without exactly one aisle").isZero();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM seat a JOIN seat c ON c.id = a.companion_seat_id WHERE c.block <> a.block""",
				Integer.class)).as("companions across an aisle").isZero();
	}

	@Test
	void theAccessibleSeatsOfTheDemoDataAreInTheFirstRowOfTheirZone() {
		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM seat WHERE accessible", Integer.class)).isPositive();

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM seat a
				WHERE a.accessible AND a.row_label <> (SELECT min(s.row_label) FROM seat s WHERE s.zone_id = a.zone_id)""",
				Integer.class)).isZero();
	}

	@Test
	void loadingTheDemoDataTwiceDoesNotDuplicateItsSeats() {
		demoData.load();
		int seats = jdbc.queryForObject("SELECT count(*) FROM seat", Integer.class);
		assertThat(seats).isPositive();

		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM seat", Integer.class)).isEqualTo(seats);
	}

	// Phase 11, case 10: the demo venues look like real ones.

	@Test
	void everyDemoVenueHasItsKindAndNoMatchSellsThePitch() throws Exception {
		demoData.load();

		String events = mvc.get().uri("/api/events").exchange().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		java.util.List<String> kinds = com.jayway.jsonpath.JsonPath.read(events, "$[*].venue.type");
		assertThat(kinds).isNotEmpty().allSatisfy(kind -> assertThat(kind).isIn("STADIUM", "ARENA", "THEATRE", "CLUB", "FESTIVAL", "ROUND_ARENA"));
		assertThat(kinds).contains("STADIUM", "ARENA", "THEATRE", "CLUB", "FESTIVAL", "ROUND_ARENA");

		java.util.List<Integer> matches = com.jayway.jsonpath.JsonPath.read(events, "$[?(@.category == 'SPORT')].id");
		assertThat(matches).isNotEmpty();
		for (Integer match : matches) {
			assertThat(mvc.get().uri("/api/events/{id}", match)).hasStatusOk()
					.bodyJson().extractingPath("$.zones[?(@.type == 'GENERAL')]").asArray().isEmpty();
		}
	}

	// Phase 11, case 26: the stadium is sold by sections, in two rings.

	@Test
	void theDemoStadiumHasTwoRingsOfSectionsEachWithItsPriceInTheMatch() throws Exception {
		demoData.load();

		String events = mvc.get().uri("/api/events").exchange().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		java.util.List<Integer> matches = com.jayway.jsonpath.JsonPath.read(events, "$[?(@.category == 'SPORT')].id");
		assertThat(matches).hasSize(1);
		String match = mvc.get().uri("/api/events/{id}", matches.get(0)).exchange().getResponse()
				.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

		java.util.List<String> names = com.jayway.jsonpath.JsonPath.read(match, "$.zones[*].name");
		assertThat(names).hasSize(28).doesNotHaveDuplicates()
				.contains("Grada Baja 101", "Grada Baja 112", "Grada Alta 201", "Grada Alta 216");
		assertThat(names.stream().filter(name -> name.startsWith("Grada Baja 1"))).hasSize(12);
		assertThat(names.stream().filter(name -> name.startsWith("Grada Alta 2"))).hasSize(16);
		java.util.List<Double> side = com.jayway.jsonpath.JsonPath.read(match, "$.zones[?(@.name == 'Grada Baja 103')].price");
		java.util.List<Double> end = com.jayway.jsonpath.JsonPath.read(match, "$.zones[?(@.name == 'Grada Baja 101')].price");
		java.util.List<Double> top = com.jayway.jsonpath.JsonPath.read(match, "$.zones[?(@.name == 'Grada Alta 201')].price");
		assertThat(side).containsExactly(90.0);
		assertThat(end).containsExactly(70.0);
		assertThat(top).containsExactly(40.0);
	}

	// Phase 11, case 27: these are the names the plans of the frontend draw (frontend/src/lib/venuePlans.ts).

	@Test
	void theOtherDemoVenuesHaveTheZonesTheirPlansDraw() {
		demoData.load();

		String zones = "SELECT z.name FROM zone z JOIN venue v ON v.id = z.venue_id WHERE v.type = ? ORDER BY z.name";
		assertThat(jdbc.queryForList(zones, String.class, "ARENA")).hasSize(31)
				.contains("Grada Baja 101", "Grada Baja 113", "Grada Alta 201", "Grada Alta 217", "Pista");
		assertThat(jdbc.queryForList(zones, String.class, "THEATRE")).hasSize(21)
				.contains("Platea Delantera 1", "Platea Delantera 3", "Platea Trasera 4", "Platea Trasera 8", "Anfiteatro 9",
						"Anfiteatro 14", "Galería 15", "Galería 21");
		assertThat(jdbc.queryForList(zones, String.class, "CLUB")).hasSize(12).contains("Balcón 1", "Balcón 11", "Pista");
		assertThat(jdbc.queryForList(zones, String.class, "FESTIVAL"))
				.containsExactlyInAnyOrder("VIP", "General", "Familias");
		assertThat(jdbc.queryForList(zones, String.class, "ROUND_ARENA")).hasSize(30)
				.contains("Grada Baja 1", "Grada Baja 12", "Grada Alta 13", "Grada Alta 30");
	}

	// Phase 11: demo sales last hours, so starting the demo again another day opens them again.

	@Test
	void startingTheDemoAgainReopensItsSalesThatHadClosed() {
		demoData.load();
		jdbc.update("UPDATE event SET sale_opens_at = sale_opens_at - interval '90 days', sale_closes_at = sale_closes_at - interval '90 days'");

		demoData.load();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM event WHERE sale_opens_at <= now() AND sale_closes_at > now()",
				Integer.class)).isOne();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM event WHERE sale_closes_at - sale_opens_at > interval '2 hours'",
				Integer.class)).isZero();
	}

	// Phase 11, case 101
	@Test
	void theSalesOfTheDemoDataLeaveHalfAnHourToOneAnotherAndOpenOnTheMinute() {
		demoData.load();

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM event a JOIN event b ON a.id < b.id AND a.series_id <> b.series_id AND a.status = 'APPROVED' AND b.status = 'APPROVED'
				WHERE a.sale_opens_at < b.sale_closes_at + interval '30 minutes'
				  AND b.sale_opens_at < a.sale_closes_at + interval '30 minutes'""", Integer.class)).as("sales too close").isZero();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM event WHERE sale_opens_at <> date_trunc('minute', sale_opens_at)
				   OR sale_closes_at <> date_trunc('minute', sale_closes_at) OR starts_at <> date_trunc('minute', starts_at)""",
				Integer.class)).as("hours with seconds").isZero();
	}

}
