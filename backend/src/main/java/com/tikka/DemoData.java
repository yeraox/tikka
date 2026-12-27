package com.tikka;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Fictional venues, events and accounts for local demos. Only active with the {@code demo} profile. */
@Component
@Profile("demo")
class DemoData {

	private static final String DEMO_PASSWORD = "demo-password";

	private final JdbcTemplate jdbc;

	private final PasswordEncoder passwordEncoder;

	DemoData(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
		this.jdbc = jdbc;
		this.passwordEncoder = passwordEncoder;
	}

	@Bean
	ApplicationRunner demoDataRunner() {
		return args -> load();
	}

	void load() {
		long organizer = account("organizer@tikka.test", "ORGANIZER");
		account("buyer@tikka.test", "BUYER");
		account("admin@tikka.test", "ADMIN");
		if (jdbc.queryForObject("SELECT count(*) FROM venue", Integer.class) > 0) {
			return;
		}

		long theatre = venue("Teatro Aurora", "THEATRE");
		long stalls = zone(theatre, "Platea", "SEATED");
		long circle = zone(theatre, "Anfiteatro", "SEATED");
		long boxes = zone(theatre, "Palcos", "SEATED");
		seats(stalls, 12, 16);
		seats(circle, 6, 18);
		seats(boxes, 4, 6);

		long arena = venue("Pabellón Norte", "ARENA");
		long east = zone(arena, "Lateral Este", "SEATED");
		long west = zone(arena, "Lateral Oeste", "SEATED");
		long arenaEnd = zone(arena, "Fondo", "SEATED");
		long arenaFloor = zone(arena, "Pista", "GENERAL");
		seats(east, 20, 25);
		seats(west, 14, 20);
		seats(arenaEnd, 10, 18);

		long stadium = venue("Estadio Municipal", "STADIUM");
		long mainLower = zone(stadium, "Tribuna Baja", "SEATED");
		long mainUpper = zone(stadium, "Tribuna Alta", "SEATED");
		long oppositeLower = zone(stadium, "Preferencia Baja", "SEATED");
		long oppositeUpper = zone(stadium, "Preferencia Alta", "SEATED");
		long north = zone(stadium, "Fondo Norte", "SEATED");
		long south = zone(stadium, "Fondo Sur", "SEATED");
		long pitch = zone(stadium, "Césped", "GENERAL");
		for (long section : new long[] { mainLower, mainUpper, oppositeLower, oppositeUpper, north, south }) {
			seats(section, 8, 24);
		}

		long club = venue("Sala Faro", "CLUB");
		long clubFloor = zone(club, "Pista", "GENERAL");

		long play = event(theatre, organizer, "El jardín de las luces", "THEATRE", 12, -5);
		eventZone(play, stalls, "35.00", null);
		eventZone(play, circle, "25.00", null);
		eventZone(play, boxes, "60.00", null);
		long dance = event(theatre, organizer, "Gala de danza contemporánea", "DANCE", 30, -1);
		eventZone(dance, stalls, "40.00", null);
		eventZone(dance, circle, "28.00", null);
		long recital = event(theatre, organizer, "Recital de piano", "MUSIC", 40, 10);
		eventZone(recital, stalls, "25.00", null);
		eventZone(recital, circle, "18.00", null);
		eventZone(recital, boxes, "45.00", null);

		long concert = event(arena, organizer, "Noches de verano", "MUSIC", 25, -2);
		eventZone(concert, east, "55.00", null);
		eventZone(concert, west, "55.00", null);
		eventZone(concert, arenaEnd, "45.00", null);
		eventZone(concert, arenaFloor, "38.00", 3000);
		long festival = event(arena, organizer, "Festival Electro Norte", "MUSIC", 60, 20);
		eventZone(festival, east, "70.00", null);
		eventZone(festival, west, "70.00", null);
		eventZone(festival, arenaFloor, "49.00", 4000);

		long match = event(stadium, organizer, "Derbi de la ciudad", "SPORT", 18, -1);
		eventZone(match, mainLower, "90.00", null);
		eventZone(match, mainUpper, "70.00", null);
		eventZone(match, oppositeLower, "75.00", null);
		eventZone(match, oppositeUpper, "55.00", null);
		eventZone(match, north, "40.00", null);
		eventZone(match, south, "40.00", null);
		long gala = event(stadium, organizer, "Gran gala benéfica", "OTHER", 90, 30);
		eventZone(gala, mainLower, "120.00", null);
		eventZone(gala, oppositeLower, "100.00", null);
		eventZone(gala, pitch, "45.00", 5000);

		long jazz = event(club, organizer, "Noche de jazz", "MUSIC", 8, -3);
		eventZone(jazz, clubFloor, "22.00", 400);
	}

	private long account(String email, String role) {
		return jdbc.queryForObject("""
				INSERT INTO account (email, password_hash, role) VALUES (?, ?, ?)
				ON CONFLICT (email) DO UPDATE SET email = EXCLUDED.email RETURNING id""", Long.class,
				email, passwordEncoder.encode(DEMO_PASSWORD), role);
	}

	private long venue(String name, String type) {
		return jdbc.queryForObject("INSERT INTO venue (name, type) VALUES (?, ?) RETURNING id", Long.class, name, type);
	}

	private long zone(long venue, String name, String type) {
		return jdbc.queryForObject("INSERT INTO zone (venue_id, name, type) VALUES (?, ?, ?) RETURNING id", Long.class,
				venue, name, type);
	}

	/** Rows A, B, C... of {@code perRow} seats. In row A, seats 1 and 5 are accessible, each with the next seat as companion. */
	private void seats(long zone, int rows, int perRow) {
		for (int row = 0; row < rows; row++) {
			String label = String.valueOf((char) ('A' + row));
			for (int number = 1; number <= perRow; number++) {
				jdbc.update("INSERT INTO seat (zone_id, row_label, number, x, y) VALUES (?, ?, ?, ?, ?)", zone, label,
						number, number * 12.0, 10.0 + row * 14.0);
			}
		}
		jdbc.update("""
				UPDATE seat s SET accessible = TRUE, companion_seat_id = (
				    SELECT c.id FROM seat c WHERE c.zone_id = s.zone_id AND c.row_label = s.row_label AND c.number = s.number + 1)
				WHERE s.zone_id = ? AND s.row_label = 'A' AND s.number IN (1, 5)""", zone);
	}

	private long event(long venue, long organizer, String name, String category, int startsInDays, int saleOpensInDays) {
		Instant now = Instant.now();
		return jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, status, category)
				VALUES (?, ?, ?, ?, ?, 'APPROVED', ?) RETURNING id""", Long.class, venue, organizer, name,
				Timestamp.from(now.plus(startsInDays, ChronoUnit.DAYS)),
				Timestamp.from(now.plus(saleOpensInDays, ChronoUnit.DAYS)), category);
	}

	private void eventZone(long event, long zone, String price, Integer capacity) {
		jdbc.update("INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (?, ?, ?::numeric, ?)",
				event, zone, price, capacity);
	}

}
