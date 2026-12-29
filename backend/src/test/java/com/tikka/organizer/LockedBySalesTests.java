package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.ManagementApiTest.EventBody;
import com.tikka.ManagementApiTest.Zone;
import com.tikka.PaymentApiTest;

/** Once somebody has bought (or is paying), the organizer can edit nothing of the event. */
class LockedBySalesTests extends PaymentApiTest {

	private Buyer organizer;

	private Buyer ana;

	private GeneralEvent party;

	@BeforeEach
	void arrange() {
		organizer = newAccountWithRole("ORGANIZER");
		ana = newBuyer();
		party = eventOnSale();
	}

	/** Two hours of sale, open since an hour ago: the event itself respects the usual rules. */
	private GeneralEvent eventOnSale() {
		GeneralEvent event = generalEvent(10);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		fixtures.saleWindow(event.eventId(), now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
		fixtures.organizedBy(event.eventId(), fixtures.accountId(organizer.email()));
		return event;
	}

	private MvcTestResult organizerView() {
		MvcTestResult view = mvc.perform(as(organizer, mvc.get().uri("/api/organizer/events/{id}", party.eventId())));
		assertThat(view).hasStatusOk();
		return view;
	}

	private EventBody currentBody() {
		MvcTestResult event = organizerView();
		List<Long> zoneIds = longs(event, "$.zones[*].zoneId");
		List<String> prices = texts(event, "$.zones[*].price");
		List<Long> capacities = longs(event, "$.zones[*].capacity");
		List<Zone> zones = new ArrayList<>();
		for (int i = 0; i < zoneIds.size(); i++) {
			zones.add(new Zone(zoneIds.get(i), prices.get(i), capacities.get(i).intValue()));
		}
		return new EventBody(party.venueId(), text(event, "$.name"), Instant.parse(text(event, "$.startsAt")),
				Instant.parse(text(event, "$.saleOpensAt")), number(event, "$.purchaseLimit"), zones)
				.withSale(Instant.parse(text(event, "$.saleOpensAt")), Instant.parse(text(event, "$.saleClosesAt")));
	}

	private MvcTestResult edit(EventBody body) {
		return mvc.perform(as(organizer, mvc.put().uri("/api/organizer/events/{id}", party.eventId()))
				.contentType(MediaType.APPLICATION_JSON).content(body.json()));
	}

	private void assertLocked() {
		String before = body(organizerView());
		EventBody current = currentBody();

		assertProblem(edit(current), 409, "EVENT_HAS_SALES");
		assertProblem(edit(current.withName("Renamed")), 409, "EVENT_HAS_SALES");
		assertProblem(edit(current.withStartsAt(current.startsAt().plus(1, ChronoUnit.DAYS))), 409, "EVENT_HAS_SALES");

		assertThat(body(organizerView())).isEqualTo(before);
	}

	private void assertCanBeRenamed() {
		MvcTestResult result = edit(currentBody().withName("Renamed"));

		assertThat(result).hasStatusOk();
		assertThat(text(organizerView(), "$.name")).isEqualTo("Renamed");
	}

	// ---------------------------------------------------------------- locked

	@Test
	void withAPaidOrderNothingCanBeEdited() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 1);

		assertLocked();
	}

	@Test
	void withAnOrderBeingPaidNothingCanBeEdited() {
		payAccepted(ana, reserved(ana, party.eventId(), quantityBody(party.zoneId(), 1)), SILENT_CARD);

		assertLocked();
	}

	@Test
	void itStaysLockedAfterTheSaleCloses() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 1);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		fixtures.saleWindow(party.eventId(), now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));

		assertLocked();
	}

	@Test
	void aRefundDoesNotUnlockItWhileAnotherOrderIsPaid() {
		String refunded = buyPlaces(ana, party.eventId(), party.zoneId(), 1);
		buyPlaces(newBuyer(), party.eventId(), party.zoneId(), 1);
		fixtures.refund(refunded);

		assertLocked();
	}

	// ---------------------------------------------------------------- not locked

	@Test
	void withOnlyAFailedOrderItCanBeEdited() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 1));
		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");

		assertCanBeRenamed();
	}

	@Test
	void withOnlyAnExpiredOrderItCanBeEdited() {
		fixtures.order(fixtures.accountId(ana.email()), party.eventId(), party.zoneId(), 1, "EXPIRED");

		assertCanBeRenamed();
	}

	@Test
	void withOnlyARefundedOrderItCanBeEdited() {
		fixtures.refund(buyPlaces(ana, party.eventId(), party.zoneId(), 1));

		assertCanBeRenamed();
	}

	@Test
	void onceUnlockedTheUsualRulesOfAnOpenSaleApply() {
		fixtures.refund(buyPlaces(ana, party.eventId(), party.zoneId(), 1));

		assertProblem(edit(currentBody().withLimit(5)), 409, "SALE_OPEN_LOCKED");
	}

	@Test
	void aReservationThatIsOnlyHeldDoesNotBlockEditing() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));

		assertCanBeRenamed();
	}

	@Test
	void theSalesOfAnotherEventDoNotBlockEditing() {
		saleIsOver(party.eventId());
		GeneralEvent other = eventOnSale();
		buyPlaces(ana, other.eventId(), other.zoneId(), 1);
		saleIsOver(other.eventId());
		saleIsOpen(party.eventId());

		assertCanBeRenamed();
	}

	// ---------------------------------------------------------------- reopening

	@Test
	void anEventWithSalesCanStillBeReopened() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 1);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		fixtures.saleWindow(party.eventId(), now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));
		String dates = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}"
				.formatted(now.plus(1, ChronoUnit.DAYS), now.plus(26, ChronoUnit.HOURS));

		assertThat(mvc.perform(as(organizer, mvc.post().uri("/api/organizer/events/{id}/reopen", party.eventId()))
				.contentType(MediaType.APPLICATION_JSON).content(dates))).hasStatusOk();
	}

}
