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

		long theatre = venue("Teatro Aurora");
		long theatreStalls = zone(theatre, "Platea", "SEATED");
		long theatreBoxes = zone(theatre, "Palcos", "SEATED");
		long arena = venue("Pabellón Norte");
		long arenaStands = zone(arena, "Gradas", "SEATED");
		long arenaFloor = zone(arena, "Pista", "GENERAL");
		long stadium = venue("Estadio Municipal");
		long stadiumMain = zone(stadium, "Tribuna", "SEATED");
		long stadiumEnd = zone(stadium, "Fondo", "SEATED");
		long stadiumPitch = zone(stadium, "Césped", "GENERAL");

		long play = event(theatre, organizer, "El jardín de las luces", 12, -5);
		eventZone(play, theatreStalls, "35.00", null);
		eventZone(play, theatreBoxes, "60.00", null);
		long recital = event(theatre, organizer, "Recital de piano", 40, 10);
		eventZone(recital, theatreStalls, "25.00", null);
		eventZone(recital, theatreBoxes, "45.00", null);
		long concert = event(arena, organizer, "Noches de verano", 25, -2);
		eventZone(concert, arenaStands, "55.00", null);
		eventZone(concert, arenaFloor, "38.00", 3000);
		long festival = event(arena, organizer, "Festival Electro Norte", 60, 20);
		eventZone(festival, arenaStands, "70.00", null);
		eventZone(festival, arenaFloor, "49.00", 4000);
		long match = event(stadium, organizer, "Derbi de la ciudad", 18, -1);
		eventZone(match, stadiumMain, "80.00", null);
		eventZone(match, stadiumEnd, "40.00", null);
		eventZone(match, stadiumPitch, "25.00", 5000);
		long gala = event(stadium, organizer, "Gran gala benéfica", 90, 30);
		eventZone(gala, stadiumMain, "120.00", null);
		eventZone(gala, stadiumPitch, "45.00", 5000);
	}

	private long account(String email, String role) {
		return jdbc.queryForObject("""
				INSERT INTO account (email, password_hash, role) VALUES (?, ?, ?)
				ON CONFLICT (email) DO UPDATE SET email = EXCLUDED.email RETURNING id""", Long.class,
				email, passwordEncoder.encode(DEMO_PASSWORD), role);
	}

	private long venue(String name) {
		return jdbc.queryForObject("INSERT INTO venue (name) VALUES (?) RETURNING id", Long.class, name);
	}

	private long zone(long venue, String name, String type) {
		return jdbc.queryForObject("INSERT INTO zone (venue_id, name, type) VALUES (?, ?, ?) RETURNING id", Long.class,
				venue, name, type);
	}

	private long event(long venue, long organizer, String name, int startsInDays, int saleOpensInDays) {
		Instant now = Instant.now();
		return jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, status)
				VALUES (?, ?, ?, ?, ?, 'APPROVED') RETURNING id""", Long.class, venue, organizer, name,
				Timestamp.from(now.plus(startsInDays, ChronoUnit.DAYS)),
				Timestamp.from(now.plus(saleOpensInDays, ChronoUnit.DAYS)));
	}

	private void eventZone(long event, long zone, String price, Integer capacity) {
		jdbc.update("INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (?, ?, ?::numeric, ?)",
				event, zone, price, capacity);
	}

}
