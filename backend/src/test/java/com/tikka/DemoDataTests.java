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
	void theDemoEastStandOfPabellonNorteHasTwentyRowsOfTwentyFiveSeats() {
		demoData.load();

		long gradas = jdbc.queryForObject("""
				SELECT z.id FROM zone z JOIN venue v ON v.id = z.venue_id
				WHERE v.name = 'Pabell\u00f3n Norte' AND z.name = 'Lateral Este'""", Long.class);

		assertThat(jdbc.queryForObject("SELECT count(*) FROM seat WHERE zone_id = ?", Integer.class, gradas))
				.isEqualTo(500);
		assertThat(jdbc.queryForObject("SELECT count(DISTINCT row_label) FROM seat WHERE zone_id = ?",
				Integer.class, gradas)).isEqualTo(20);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM (SELECT row_label FROM seat WHERE zone_id = ?
				GROUP BY row_label HAVING count(*) <> 25) odd""", Integer.class, gradas)).isZero();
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
		assertThat(kinds).isNotEmpty().allSatisfy(kind -> assertThat(kind).isIn("STADIUM", "ARENA", "THEATRE", "CLUB"));
		assertThat(kinds).contains("STADIUM", "ARENA", "THEATRE", "CLUB");

		java.util.List<Integer> matches = com.jayway.jsonpath.JsonPath.read(events, "$[?(@.category == 'SPORT')].id");
		assertThat(matches).isNotEmpty();
		for (Integer match : matches) {
			assertThat(mvc.get().uri("/api/events/{id}", match)).hasStatusOk()
					.bodyJson().extractingPath("$.zones[?(@.type == 'GENERAL')]").asArray().isEmpty();
		}
	}

}
