package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;

/** What the public list says about the sale of each event, and the closing time shown to everybody. */
class SaleStateTests extends PaymentApiTest {

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		party = generalEvent(3);
		ana = newBuyer();
	}

	private MvcTestResult publicList() {
		MvcTestResult list = mvc.perform(mvc.get().uri("/api/events"));
		assertThat(list).hasStatusOk();
		return list;
	}

	private void assertSaleState(long eventId, String expected) {
		assertThat(texts(publicList(), "$[?(@.id == " + eventId + ")].saleState")).containsExactly(expected);
	}

	private void close(long eventId) {
		Instant now = Instant.now();
		fixtures.saleWindow(eventId, now.minus(3, ChronoUnit.HOURS), now.minusSeconds(2));
	}

	@Test
	void beforeTheOpeningItIsNotYet() {
		Instant now = Instant.now();
		fixtures.saleWindow(party.eventId(), now.plus(1, ChronoUnit.MINUTES), now.plus(2, ChronoUnit.HOURS));

		assertSaleState(party.eventId(), "NOT_YET");
	}

	@Test
	void duringTheWindowItIsOnSale() {
		Instant now = Instant.now();
		fixtures.saleWindow(party.eventId(), now.minusSeconds(2), now.plus(1, ChronoUnit.MINUTES));

		assertSaleState(party.eventId(), "ON_SALE");
	}

	@Test
	void withOneZoneFullAndAnotherWithPlacesItIsStillOnSale() {
		long terrace = fixtures.zone(party.venueId(), "Terrace", "GENERAL");
		fixtures.eventZone(party.eventId(), terrace, "20.00", 1);
		buyPlaces(ana, party.eventId(), party.zoneId(), 3);

		assertSaleState(party.eventId(), "ON_SALE");
	}

	@Test
	void withEveryZoneFullItIsSoldOut() {
		long terrace = fixtures.zone(party.venueId(), "Terrace", "GENERAL");
		fixtures.eventZone(party.eventId(), terrace, "20.00", 1);
		buyPlaces(ana, party.eventId(), party.zoneId(), 3);
		buyPlaces(newBuyer(), party.eventId(), terrace, 1);

		assertSaleState(party.eventId(), "SOLD_OUT");
	}

	@Test
	void soldOutStaysSoldOutOnceTheWindowHasClosed() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 3);
		close(party.eventId());

		assertSaleState(party.eventId(), "SOLD_OUT");
	}

	@Test
	void closedWithASinglePlaceLeftItIsClosed() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 2);
		close(party.eventId());

		assertSaleState(party.eventId(), "CLOSED");
	}

	@Test
	void theListAndTheDetailCarryTheClosingTime() {
		long venue = fixtures.venue("Teatro Aurora");
		long event = fixtures.event(venue, "Gala", "APPROVED", Instant.parse("2099-06-01T20:00:00Z"),
				Instant.parse("2099-03-01T10:00:00Z"), Instant.parse("2099-03-01T14:30:00Z"));

		MvcTestResult detail = mvc.perform(mvc.get().uri("/api/events/{id}", event));

		assertThat(detail).hasStatusOk();
		assertThat(text(detail, "$.saleClosesAt")).isEqualTo("2099-03-01T14:30:00Z");
		assertThat(texts(publicList(), "$[?(@.id == " + event + ")].saleClosesAt"))
				.containsExactly("2099-03-01T14:30:00Z");
	}

}
