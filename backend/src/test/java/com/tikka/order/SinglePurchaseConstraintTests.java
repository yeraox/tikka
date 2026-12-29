package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Phase 11, case 63: PostgreSQL has the last word on "one purchase per account and event". Through the API
 * it is stopped earlier, so the constraint is tested directly with SQL.
 */
class SinglePurchaseConstraintTests extends OrderApiTest {

	private SeatedEvent show;

	private long ana;

	private long bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		ana = fixtures.accountId(newBuyer().email());
		bob = fixtures.accountId(newBuyer().email());
	}

	private UUID order(long account, String status) {
		return fixtures.order(account, show.eventId(), show.zoneId(), 1, status);
	}

	// Case 63
	@ParameterizedTest
	@CsvSource({ "PENDING, PENDING", "PENDING, PAID", "PAID, PENDING", "PAID, PAID" })
	void anAccountCannotHaveTwoActiveOrdersInTheSameEvent(String first, String second) {
		order(ana, first);

		assertThatThrownBy(() -> order(ana, second)).isInstanceOf(DataIntegrityViolationException.class);
	}

	// Case 63
	@Test
	void anActiveOrderInAnotherZoneOfTheSameEventIsRejectedToo() {
		long floor = fixtures.zone(show.venueId(), "Floor", "GENERAL");
		fixtures.eventZone(show.eventId(), floor, "30.00", 10);
		order(ana, "PAID");

		assertThatThrownBy(() -> fixtures.order(ana, show.eventId(), floor, 1, "PENDING"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// Cases 59 and 63
	@Test
	void ordersThatAreNoLongerActiveDoNotPreventANewOne() {
		for (String status : new String[] { "FAILED", "FAILED", "EXPIRED", "EXPIRED", "REFUNDED", "REFUNDED" }) {
			order(ana, status);
		}

		assertThatCode(() -> order(ana, "PENDING")).doesNotThrowAnyException();
	}

	// Cases 59 and 63
	@Test
	void refundingAPurchaseMakesRoomForAnother() {
		fixtures.refund(order(ana, "PAID").toString());

		assertThatCode(() -> order(ana, "PENDING")).doesNotThrowAnyException();
	}

	// Cases 60 and 63
	@Test
	void anotherAccountOrAnotherEventIsNotAffected() {
		SeatedEvent other = anotherEventInTheSameVenue(show);
		order(ana, "PAID");

		assertThatCode(() -> order(bob, "PAID")).doesNotThrowAnyException();
		assertThatCode(() -> fixtures.order(ana, other.eventId(), other.zoneId(), 1, "PAID")).doesNotThrowAnyException();
	}

}
