package com.tikka.loadtest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.tikka.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tests of the checker the load test ends with ({@code load-test/check-invariants.sql}, phase 9).
 * A checker that can never fail proves nothing, so the corrupt cases remove, inside a transaction that
 * is rolled back, the protection PostgreSQL would normally give, and check that the checker notices.
 */
class InvariantsCheckTests extends IntegrationTest {

	/** The statements of the script, in order. Statement 6 and 7 are the per-account and per-card limits. */
	private static final int EXPECTED_QUERIES = 8;

	@Autowired
	private TransactionTemplate tx;

	private long venue;

	private long seated;

	private long general;

	private long event;

	private long[] seats;

	private long ana;

	private long bob;

	@BeforeEach
	void arrange() {
		venue = fixtures.venue("Venue");
		seated = fixtures.zone(venue, "Stalls", "SEATED");
		general = fixtures.zone(venue, "Floor", "GENERAL");
		seats = fixtures.seats(seated, "A", 4);
		event = fixtures.approvedEvent(venue, "Event", 30);
		fixtures.eventZone(event, seated, "50.00", null);
		fixtures.eventZone(event, general, "20.00", 5);
		ana = account("ana@mail.com");
		bob = account("bob@mail.com");
	}

	private long account(String email) {
		return jdbc.queryForObject("""
				INSERT INTO account (email, password_hash, role) VALUES (?, 'x', 'BUYER') RETURNING id""", Long.class, email);
	}

	// ---------------------------------------------------------------- reading the script

	private static List<String> queries() {
		try {
			StringBuilder script = new StringBuilder();
			for (String line : Files.readAllLines(Path.of("..", "load-test", "check-invariants.sql"))) {
				if (!line.trim().startsWith("--")) {
					script.append(line).append('\n');
				}
			}
			List<String> found = new ArrayList<>();
			for (String statement : script.toString().split(";")) {
				if (!statement.isBlank()) {
					found.add(statement.trim());
				}
			}
			return found;
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** How many rows each query returns, as the load test would run them. */
	private List<Integer> rowsPerQuery() {
		return queries().stream().map(sql -> jdbc.queryForList(sql).size()).toList();
	}

	/** Runs the arrangement inside a transaction, returns what the checker finds there, and undoes everything. */
	private List<Integer> findingsAfter(Consumer<org.springframework.jdbc.core.JdbcTemplate> corruption) {
		return tx.execute(status -> {
			corruption.accept(jdbc);
			List<Integer> found = rowsPerQuery();
			status.setRollbackOnly();
			return found;
		});
	}

	private static void assertOnlyQuery(List<Integer> rows, int query) {
		for (int i = 0; i < rows.size(); i++) {
			if (i + 1 == query) {
				assertThat(rows.get(i)).as("rows of query %d", query).isEqualTo(1);
			}
			else {
				assertThat(rows.get(i)).as("rows of query %d", i + 1).isZero();
			}
		}
	}

	/** Removes the "one purchase per account and event" rule (phase 11, case 63), whatever its name. */
	private static void allowSeveralPurchasesPerAccount(org.springframework.jdbc.core.JdbcTemplate db) {
		db.queryForList("""
				SELECT indexname FROM pg_indexes
				WHERE schemaname = 'public' AND tablename = 'orders' AND indexdef LIKE 'CREATE UNIQUE INDEX%'
				  AND indexdef LIKE '%account_id%' AND indexdef LIKE '%event_id%'""", String.class)
				.forEach(index -> db.execute("DROP INDEX " + index));
	}

	private void paidTicket(UUID order, Long seat) {
		jdbc.update("INSERT INTO ticket (code, order_id, seat_id) VALUES (?, ?, ?)", UUID.randomUUID().toString().substring(0, 18), order, seat);
	}

	/** A paid order of a general zone with the tickets it must have: one per place. */
	private UUID paidGeneral(long account, int places) {
		UUID order = fixtures.order(account, event, general, places, "PAID");
		for (int i = 0; i < places; i++) {
			paidTicket(order, null);
		}
		return order;
	}

	// ---------------------------------------------------------------- case 10

	@Test
	void theScriptHasTheExpectedQueries() {
		assertThat(queries()).hasSize(EXPECTED_QUERIES).allSatisfy(sql -> assertThat(sql).startsWith("SELECT"));
	}

	// ---------------------------------------------------------------- cases 1, 2 and 9

	@Test
	void withAnEmptyDatabaseNothingIsFound() {
		assertThat(rowsPerQuery()).containsOnly(0).hasSize(EXPECTED_QUERIES);
	}

	@Test
	void normalPurchasesOfEveryStatusAreNotFound() {
		UUID paid = fixtures.order(ana, event, seated, 1, "PAID");
		fixtures.orderSeat(paid, event, seats[0], true);
		paidTicket(paid, seats[0]);
		UUID pending = fixtures.order(bob, event, seated, 1, "PENDING");
		fixtures.orderSeat(pending, event, seats[1], true);
		// the same seat as the paid one, in orders that no longer hold it
		for (String status : List.of("FAILED", "EXPIRED", "REFUNDED")) {
			UUID gone = fixtures.order(bob, event, seated, 1, status);
			fixtures.orderSeat(gone, event, seats[0], false);
		}
		paidGeneral(account("carol@mail.com"), 2);
		fixtures.order(account("dan@mail.com"), event, general, 3, "PENDING");
		fixtures.order(bob, event, general, 4, "FAILED");

		assertThat(rowsPerQuery()).containsOnly(0);
	}

	@Test
	void theSameSeatInTwoDifferentEventsIsNotADuplicate() {
		long other = fixtures.approvedEvent(venue, "Other event", 40);
		fixtures.eventZone(other, seated, "50.00", null);
		UUID first = fixtures.order(ana, event, seated, 1, "PAID");
		fixtures.orderSeat(first, event, seats[0], true);
		paidTicket(first, seats[0]);
		UUID second = fixtures.order(bob, other, seated, 1, "PAID");
		fixtures.orderSeat(second, other, seats[0], true);
		paidTicket(second, seats[0]);

		assertThat(rowsPerQuery()).containsOnly(0);
	}

	// ---------------------------------------------------------------- cases 3 to 8: the checker must notice

	@Test
	void aSeatActiveInTwoOrdersOfTheSameEventIsFound() {
		List<Integer> rows = findingsAfter(db -> {
			db.execute("DROP INDEX order_seat_one_active_per_event_idx");
			UUID first = fixtures.order(ana, event, seated, 1, "PENDING");
			UUID second = fixtures.order(bob, event, seated, 1, "PENDING");
			fixtures.orderSeat(first, event, seats[0], true);
			fixtures.orderSeat(second, event, seats[0], true);
		});

		assertOnlyQuery(rows, 1);
	}

	@Test
	void twoPaidTicketsOfTheSameSeatAndEventAreFound() {
		List<Integer> rows = findingsAfter(db -> {
			UUID first = fixtures.order(ana, event, seated, 1, "PAID");
			UUID second = fixtures.order(bob, event, seated, 1, "PAID");
			paidTicket(first, seats[0]);
			paidTicket(second, seats[0]);
		});

		assertOnlyQuery(rows, 2);
	}

	@Test
	void aTicketOfARefundedOrderIsNotACompetingPaidTicketOfTheSameSeat() {
		List<Integer> rows = findingsAfter(db -> {
			UUID paid = fixtures.order(ana, event, seated, 1, "PAID");
			UUID refunded = fixtures.order(bob, event, seated, 1, "REFUNDED");
			paidTicket(paid, seats[0]);
			paidTicket(refunded, seats[0]);
		});

		// only query 5 (a ticket of an order that was not paid); query 2 counts paid tickets only
		assertOnlyQuery(rows, 5);
	}

	@Test
	void aGeneralZoneAboveItsCapacityIsFound() {
		List<Integer> rows = findingsAfter(db -> {
			paidGeneral(ana, 3);
			fixtures.order(bob, event, general, 3, "PENDING");
		});

		assertOnlyQuery(rows, 3);
	}

	@Test
	void aGeneralZoneExactlyAtItsCapacityIsNotFound() {
		paidGeneral(ana, 2);
		fixtures.order(bob, event, general, 3, "PENDING");

		assertThat(rowsPerQuery()).containsOnly(0);
	}

	@Test
	void aPaidOrderWithFewerOrMoreTicketsThanPlacesIsFound() {
		List<Integer> fewer = findingsAfter(db -> {
			UUID order = fixtures.order(ana, event, seated, 2, "PAID");
			paidTicket(order, seats[0]);
		});
		List<Integer> more = findingsAfter(db -> {
			UUID order = fixtures.order(ana, event, seated, 1, "PAID");
			paidTicket(order, seats[0]);
			paidTicket(order, seats[1]);
		});
		List<Integer> none = findingsAfter(db -> fixtures.order(ana, event, general, 1, "PAID"));

		assertOnlyQuery(fewer, 4);
		assertOnlyQuery(more, 4);
		assertOnlyQuery(none, 4);
	}

	@Test
	void aTicketOfAnOrderThatWasNotPaidIsFound() {
		for (String status : List.of("PENDING", "FAILED", "EXPIRED", "REFUNDED")) {
			List<Integer> rows = findingsAfter(db -> {
				UUID order = fixtures.order(ana, event, seated, 1, status);
				paidTicket(order, seats[0]);
			});

			assertOnlyQuery(rows, 5);
		}
	}

	@Test
	void anAccountAboveTheLimitOfTheEventIsFound() {
		List<Integer> rows = findingsAfter(db -> {
			paidGeneral(ana, 5); // the limit of the event is 4 by default, the capacity of the zone 5
		});

		// each order has a card of its own, so the card is above the limit too
		assertThat(rows).containsExactly(0, 0, 0, 0, 0, 1, 1, 0);
	}

	// Phase 11, case 63
	@Test
	void anAccountWithTwoPurchasesInTheSameEventIsFound() {
		List<Integer> rows = findingsAfter(db -> {
			allowSeveralPurchasesPerAccount(db);
			paidGeneral(ana, 2);
			fixtures.order(ana, event, general, 1, "PENDING");
		});

		assertOnlyQuery(rows, 8);
	}

	@Test
	void aCardAboveTheLimitOfTheEventIsFound() {
		List<Integer> rows = findingsAfter(db -> {
			UUID first = paidGeneral(ana, 2);
			UUID second = paidGeneral(bob, 3);
			db.update("UPDATE orders SET card_fingerprint = 'shared' WHERE id IN (?, ?)", first, second);
		});

		assertOnlyQuery(rows, 7);
	}

	@Test
	void anAccountExactlyAtTheLimitIsNotFound() {
		paidGeneral(ana, 4);
		fixtures.order(ana, event, general, 3, "FAILED");

		assertThat(rowsPerQuery()).containsOnly(0);
	}

}
