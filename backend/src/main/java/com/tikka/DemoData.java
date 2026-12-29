package com.tikka;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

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

	/** One clock for all the hours, on the minute: read once per event, the gaps between sales fell short by milliseconds. */
	private Instant now;

	DemoData(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
		this.jdbc = jdbc;
		this.passwordEncoder = passwordEncoder;
	}

	@Bean
	ApplicationRunner demoDataRunner() {
		return args -> load();
	}

	void load() {
		now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
		long organizer = account("organizer@tikka.test", "ORGANIZER");
		account("buyer@tikka.test", "BUYER");
		account("admin@tikka.test", "ADMIN");
		if (jdbc.queryForObject("SELECT count(*) FROM venue", Integer.class) > 0) {
			reopenSales();
			return;
		}
		long theatre = venue("Teatro Aurora", "THEATRE");
		long[] frontStalls = sections(theatre, "Platea Delantera", 1, 3, 4, 12);
		long[] rearStalls = sections(theatre, "Platea Trasera", 4, 5, 6, 9);
		long[] circle = sections(theatre, "Anfiteatro", 9, 6, 5, 8);
		long[] gallery = sections(theatre, "Galería", 15, 7, 4, 9);

		long arena = venue("Pabellón Norte", "ARENA");
		long[] arenaLower = sections(arena, "Grada Baja", 101, 13, 9, 10);
		long[] arenaUpper = sections(arena, "Grada Alta", 201, 17, 10, 13);
		long arenaFloor = zone(arena, "Pista", "GENERAL");

		long stadium = venue("Estadio Municipal", "STADIUM");
		long[] lower = sections(stadium, "Grada Baja", 101, 12, 6, 12);
		long[] upper = sections(stadium, "Grada Alta", 201, 16, 7, 12);
		long pitch = zone(stadium, "Césped", "GENERAL");

		long club = venue("Sala Faro", "CLUB");
		long[] balcony = sections(club, "Balcón", 1, 11, 2, 6);
		long clubFloor = zone(club, "Pista", "GENERAL");

		long valley = venue("Parque del Valle", "FESTIVAL");
		long vip = zone(valley, "VIP", "GENERAL");
		long general = zone(valley, "General", "GENERAL");
		long families = zone(valley, "Familias", "GENERAL");

		long round = venue("Plaza de la Luna", "ROUND_ARENA");
		long[] roundLower = sections(round, "Grada Baja", 1, 12, 5, 10);
		long[] roundUpper = sections(round, "Grada Alta", 13, 18, 8, 10);

		long play = event(theatre, organizer, "El jardín de las luces", "THEATRE", 12, onSale(1));
		prices(play, frontStalls, "58.00");
		prices(play, rearStalls, "58.00");
		prices(play, circle, "42.00");
		prices(play, gallery, "28.00");
		anotherDate(play, 13);
		anotherDate(play, 14);

		long dance = event(theatre, organizer, "Gala de danza contemporánea", "DANCE", 30, onSale(2));
		prices(dance, frontStalls, "40.00");
		prices(dance, rearStalls, "40.00");
		prices(dance, circle, "28.00");

		long recital = event(theatre, organizer, "Recital de piano", "MUSIC", 40, inDays(10));
		prices(recital, frontStalls, "45.00");
		prices(recital, rearStalls, "25.00");
		prices(recital, circle, "18.00");

		long concert = event(arena, organizer, "Noches de verano", "MUSIC", 25, onSale(0));
		prices(concert, arenaLower, "55.00");
		prices(concert, arenaUpper, "38.00");
		eventZone(concert, arenaFloor, "45.00", 3000);

		long electro = event(arena, organizer, "Festival Electro Norte", "MUSIC", 60, inDays(20));
		prices(electro, arenaLower, "70.00");
		eventZone(electro, arenaFloor, "49.00", 4000);

		long match = event(stadium, organizer, "Derbi de la ciudad", "SPORT", 18, onSale(3));
		ringPrices(match, lower, "90.00", "70.00");
		ringPrices(match, upper, "70.00", "40.00");

		long gala = event(stadium, organizer, "Gran gala benéfica", "OTHER", 90, inDays(30));
		ringPrices(gala, lower, "120.00", "100.00");
		eventZone(gala, pitch, "45.00", 5000);

		long jazz = event(club, organizer, "Noche de jazz", "MUSIC", 8, onSale(4));
		prices(jazz, balcony, "40.00");
		eventZone(jazz, clubFloor, "22.00", 350);

		long outdoors = event(valley, organizer, "Festival del Valle", "MUSIC", 45, onSale(5));
		eventZone(outdoors, vip, "140.00", 500);
		eventZone(outdoors, general, "65.00", 4000);
		eventZone(outdoors, families, "40.00", 600);

		long circus = event(round, organizer, "Noche de circo", "OTHER", 35, onSale(6));
		prices(circus, roundLower, "60.00");
		prices(circus, roundUpper, "40.00");

		// Its sale is over with places left: the organizer can open it again.
		long comedy = event(club, organizer, "Monólogos en la Sala Faro", "OTHER", 20, inDays(-2));
		prices(comedy, balcony, "18.00");
		eventZone(comedy, clubFloor, "12.00", 200);
	}

	/** The events whose sales follow one another, in the order of {@link #onSale}. */
	private static final List<String> ON_SALE = List.of("Noches de verano", "El jardín de las luces",
			"Gala de danza contemporánea", "Derbi de la ciudad", "Noche de jazz", "Festival del Valle", "Noche de circo");

	/** Sales last two hours and the demo is started on any day: the ones that have closed are given the next free hours. */
	private void reopenSales() {
		Instant opening = onSale(0);
		for (String name : ON_SALE) {
			opening = nextFree(opening);
			int reopened = jdbc.update("""
					UPDATE event SET sale_opens_at = ?, sale_closes_at = ?
					WHERE name = ? AND status = 'APPROVED' AND sale_closes_at <= now()
					  AND (SELECT min(f.starts_at) FROM event f WHERE f.series_id = event.series_id) >= ?
					  AND organizer_id = (SELECT id FROM account WHERE email = 'organizer@tikka.test')""",
					Timestamp.from(opening), Timestamp.from(closing(opening)), name,
					Timestamp.from(closing(opening).plus(1, ChronoUnit.HOURS)));
			if (reopened > 0) {
				opening = closing(opening).plus(30, ChronoUnit.MINUTES);
			}
		}
	}

	/** From that moment on, the first opening that leaves half an hour to every other sale. */
	private Instant nextFree(Instant opening) {
		List<Timestamp> closings = jdbc.queryForList("""
				SELECT sale_closes_at FROM event
				WHERE status = 'APPROVED' AND sale_closes_at > now() AND sale_opens_at < ? AND sale_closes_at > ?
				ORDER BY sale_closes_at DESC LIMIT 1""", Timestamp.class,
				Timestamp.from(closing(opening).plus(30, ChronoUnit.MINUTES)), Timestamp.from(opening.minus(30, ChronoUnit.MINUTES)));
		return closings.isEmpty() ? opening : nextFree(closings.getFirst().toInstant().plus(30, ChronoUnit.MINUTES));
	}

	/** One sale at a time: the first opened just now, and each of the others half an hour after the previous one. */
	private Instant onSale(int position) {
		return now.minus(1, ChronoUnit.MINUTES).plus(position * 150L, ChronoUnit.MINUTES);
	}

	private Instant inDays(int days) {
		return now.plus(days, ChronoUnit.DAYS);
	}

	private static Instant closing(Instant opening) {
		return opening.plus(2, ChronoUnit.HOURS);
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

	/** Numbered sections of a stand ("Grada Baja 101", "Grada Baja 102"...), each a zone with its own seats. */
	private long[] sections(long venue, String stand, int first, int count, int rows, int perRow) {
		long[] ids = new long[count];
		for (int i = 0; i < count; i++) {
			ids[i] = zone(venue, stand + " " + (first + i), "SEATED");
			seats(ids[i], rows, perRow);
		}
		return ids;
	}

	private void prices(long event, long[] sections, String price) {
		for (long section : sections) {
			eventZone(event, section, price, null);
		}
	}

	/** The sections along the sides cost more than those of the ends (an eighth of the ring on each side of its middle). */
	private void ringPrices(long event, long[] ring, String side, String end) {
		for (int i = 0; i < ring.length; i++) {
			double turn = (i + 0.5) / ring.length;
			boolean atAnEnd = turn < 0.125 || turn > 0.875 || Math.abs(turn - 0.5) < 0.125;
			eventZone(event, ring[i], atAnEnd ? end : side, null);
		}
	}

	/**
	 * Rows A, B, C... of {@code perRow} seats with an aisle in the middle. In row A the first seat and the one after
	 * the aisle are accessible, each with the next seat as companion.
	 */
	private void seats(long zone, int rows, int perRow) {
		int beforeAisle = (perRow + 1) / 2;
		for (int row = 0; row < rows; row++) {
			String label = String.valueOf((char) ('A' + row));
			for (int number = 1; number <= perRow; number++) {
				jdbc.update("INSERT INTO seat (zone_id, row_label, number, block, x, y) VALUES (?, ?, ?, ?, ?, ?)", zone, label,
						number, number <= beforeAisle ? 1 : 2, number * 12.0, 10.0 + row * 14.0);
			}
		}
		jdbc.update("""
				UPDATE seat s SET accessible = TRUE, companion_seat_id = (
				    SELECT c.id FROM seat c WHERE c.zone_id = s.zone_id AND c.row_label = s.row_label AND c.number = s.number + 1)
				WHERE s.zone_id = ? AND s.row_label = 'A' AND s.number IN (1, ?)""", zone, beforeAisle + 1);
	}

	private long event(long venue, long organizer, String name, String category, int startsInDays, Instant saleOpensAt) {
		return jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, category)
				VALUES (?, ?, ?, ?, ?, ?, 'APPROVED', ?) RETURNING id""", Long.class, venue, organizer, name,
				Timestamp.from(inDays(startsInDays)), Timestamp.from(saleOpensAt), Timestamp.from(closing(saleOpensAt)), category);
	}

	/** One more function of the event, with the same zones and prices. */
	private void anotherDate(long main, int startsInDays) {
		long function = jdbc.queryForObject("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, category, main_id)
				SELECT venue_id, organizer_id, name, ?, sale_opens_at, sale_closes_at, status, category, id FROM event WHERE id = ?
				RETURNING id""", Long.class, Timestamp.from(inDays(startsInDays)), main);
		jdbc.update("INSERT INTO event_zone (event_id, zone_id, price, capacity) SELECT ?, zone_id, price, capacity FROM event_zone WHERE event_id = ?",
				function, main);
	}

	private void eventZone(long event, long zone, String price, Integer capacity) {
		jdbc.update("INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (?, ?, ?::numeric, ?)",
				event, zone, price, capacity);
	}

}
