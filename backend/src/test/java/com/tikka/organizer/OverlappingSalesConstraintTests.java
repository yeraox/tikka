package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import com.tikka.IntegrationTest;

/**
 * Phase 11, case 72: the last word belongs to PostgreSQL. Through the API this is never reached because the
 * application stops it first, so the constraint is tested directly with SQL. The 30 minutes between sales are
 * the application's rule, not the database's.
 */
class OverlappingSalesConstraintTests extends IntegrationTest {

	private static final Instant BASE = Instant.parse("2031-05-01T10:00:00Z");

	private long venue;

	/** Approved, and sells in the minutes 0 to 90. */
	private long approved;

	@BeforeEach
	void arrange() {
		venue = fixtures.venue("Venue");
		approved = sale("APPROVED", 0, 90);
	}

	private static Instant minute(long minutes) {
		return BASE.plus(minutes, ChronoUnit.MINUTES);
	}

	private long sale(String status, long opens, long closes) {
		return fixtures.event(venue, "Event", status, BASE.plus(20, ChronoUnit.DAYS), minute(opens), minute(closes));
	}

	private void approve(long event) {
		jdbc.update("UPDATE event SET status = 'APPROVED' WHERE id = ?", event);
	}

	private int approvedEvents() {
		return jdbc.queryForObject("SELECT count(*) FROM event WHERE status = 'APPROVED'", Integer.class);
	}

	// ---------------------------------------------------------------- rejected

	// Case 72
	@ParameterizedTest(name = "from minute {0} to {1}")
	@CsvSource({ "0, 90", "89, 200", "-100, 1", "30, 60", "-10, 100" })
	void anApprovedEventWhoseSaleOverlapsAnotherCannotBeInserted(long opens, long closes) {
		assertThatThrownBy(() -> sale("APPROVED", opens, closes)).isInstanceOf(DataIntegrityViolationException.class);

		assertThat(approvedEvents()).isEqualTo(1);
	}

	// Case 72
	@ParameterizedTest
	@ValueSource(strings = { "DRAFT", "IN_REVIEW", "REJECTED" })
	void anEventWhoseSaleOverlapsAnApprovedOneCannotBecomeApproved(String status) {
		long event = sale(status, 60, 180);

		assertThatThrownBy(() -> approve(event)).isInstanceOf(DataIntegrityViolationException.class);

		assertThat(approvedEvents()).isEqualTo(1);
	}

	// Case 72
	@Test
	void theHoursOfAnApprovedEventCannotBeMovedOntoThoseOfAnother() {
		long later = sale("APPROVED", 200, 300);

		assertThatThrownBy(() -> fixtures.saleWindow(later, minute(60), minute(160)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> fixtures.saleWindow(later, minute(89), minute(300)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> fixtures.saleWindow(approved, minute(0), minute(201)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// ---------------------------------------------------------------- accepted

	// Case 72
	@Test
	void salesThatAreBackToBackAreAccepted() {
		assertThatCode(() -> sale("APPROVED", 90, 200)).doesNotThrowAnyException();
		assertThatCode(() -> sale("APPROVED", -100, 0)).doesNotThrowAnyException();

		assertThat(approvedEvents()).isEqualTo(3);
	}

	// Case 72
	@ParameterizedTest
	@ValueSource(strings = { "DRAFT", "IN_REVIEW", "REJECTED" })
	void eventsThatAreNotApprovedCanOverlap(String status) {
		assertThatCode(() -> {
			sale(status, 0, 90);
			sale(status, 0, 90);
		}).doesNotThrowAnyException();
	}

	// Case 72
	@Test
	void anApprovedEventCanMoveItsHoursOverItsOwnPreviousOnes() {
		assertThatCode(() -> fixtures.saleWindow(approved, minute(30), minute(120))).doesNotThrowAnyException();
	}

}
