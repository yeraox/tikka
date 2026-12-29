package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.SseClient.Event;

/**
 * Cases 1 to 4, 7, 8, 10 to 14: the real-time map of an event. Connections are real; actions go
 * through the HTTP API of the same application. The heartbeat keeps its default (15 s).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION })
class MapStreamTests extends RealtimeApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		show = seatedEvent(6);
		ana = newBuyer();
		bob = newBuyer();
	}

	private String streamPath(long eventId) {
		return "/api/events/" + eventId + "/stream";
	}

	// ---------------------------------------------------------------- case 1: events that cannot be watched

	@Test
	void anEventThatDoesNotExistIsNotFound() {
		SseClient client = connect(port, streamPath(987654), null);

		assertThat(client.status()).isEqualTo(404);
		assertThat(problemCode(client.errorBody())).isEqualTo("EVENT_NOT_FOUND");
	}

	@ParameterizedTest
	@ValueSource(strings = { "DRAFT", "IN_REVIEW", "REJECTED" })
	void anEventThatIsNotApprovedIsNotFound(String status) {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		fixtures.seats(zone, "A", 2);
		Instant now = Instant.now();
		long event = fixtures.event(venue, "Not approved", status, now.plus(30, ChronoUnit.DAYS),
				now.minus(1, ChronoUnit.DAYS));
		fixtures.eventZone(event, zone, "50.00", 2);

		SseClient client = connect(port, streamPath(event), null);

		assertThat(client.status()).isEqualTo(404);
		assertThat(problemCode(client.errorBody())).isEqualTo("EVENT_NOT_FOUND");
	}

	// ---------------------------------------------------------------- case 2: opening

	@Test
	void theMapOpensWithoutASessionAsAnEventStream() {
		SseClient client = connect(port, streamPath(show.eventId()), null);

		assertThat(client.status()).isEqualTo(200);
		assertThat(client.contentType()).startsWith("text/event-stream");
	}

	@Test
	void theFirstEventOfTheMapIsReadyWithAnEmptyObject() {
		SseClient client = connect(port, streamPath(show.eventId()), null);

		Event first = client.next();

		assertThat(first.name()).isEqualTo("ready");
		assertThat(first.data()).isEqualToIgnoringWhitespace("{}");
	}

	@Test
	void theMapAlsoOpensForAnEventWhoseSaleHasNotOpenedYet() {
		SeatedEvent later = seatedEventWithSaleOpeningAt(2, Instant.now().plus(1, ChronoUnit.DAYS));

		SseClient client = connect(port, streamPath(later.eventId()), null);

		assertThat(client.status()).isEqualTo(200);
		assertReady(client);
	}

	@Test
	void changesMadeBeforeConnectingAreNotReplayed() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		SseClient map = mapOf(show.eventId());

		map.expectNothing();
	}

	@Test
	void noPingArrivesBeforeTheDefaultIntervalHasPassed() throws InterruptedException {
		SseClient map = mapOf(show.eventId());

		Thread.sleep(3000);

		assertThat(map.pings()).isEmpty();
	}

	// ---------------------------------------------------------------- case 3: reserving

	@Test
	void reservingSeatsAnnouncesThemAsHeldInTheirZone() {
		SseClient map = mapOf(show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		expectSeats(map, show.zoneId(), "HELD", show.seat(0), show.seat(1));
	}

	@Test
	void reservingAnAccessibleSeatWithItsCompanionAnnouncesBothAsHeld() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long zone = fixtures.zone(venue, "Stalls", "SEATED");
		long[] pair = fixtures.accessibleSeatWithCompanion(zone, "A", 1);
		SeatedEvent accessible = openSale(venue, zone, pair);
		SseClient map = mapOf(accessible.eventId());

		reserved(ana, accessible.eventId(), seatsBody(zone, true, pair));

		expectSeats(map, zone, "HELD", pair);
	}

	@Test
	void eachReservationAnnouncesExactlyOneMessage() {
		SseClient map = mapOf(show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		map.expectNothing();
	}

	// ---------------------------------------------------------------- case 4: releasing

	@Test
	void releasingAReservationAnnouncesItsSeatsAsFree() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		SseClient map = mapOf(show.eventId());

		assertThat(release(ana, reservation)).hasStatus(204);

		expectSeats(map, show.zoneId(), "FREE", show.seat(0), show.seat(1));
		map.expectNothing();
	}

	// ---------------------------------------------------------------- case 7: payment approved

	@Test
	void anApprovedPaymentAnnouncesTheSeatsAsSoldWithNoFreeInBetween() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0), show.seat(1));

		payAndSettle(ana, reservation);

		expectSeats(map, show.zoneId(), "SOLD", show.seat(0), show.seat(1));
		map.expectNothing();
	}

	@Test
	void aWebhookThatApprovesAnOrderAnnouncesTheSeatsAsSold() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(2)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		expectSeats(map, show.zoneId(), "HELD", show.seat(2));

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		expectSeats(map, show.zoneId(), "SOLD", show.seat(2));
	}

	// ---------------------------------------------------------------- case 8: payment declined

	@Test
	void theFirstRejectionAnnouncesNothingAndTheSecondAnnouncesTheSeatsAsFree() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0), show.seat(1));

		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		map.expectNothing();

		awaitStatus(ana, payAccepted(ana, reservation, DECLINED_CARD), "FAILED");
		expectSeats(map, show.zoneId(), "FREE", show.seat(0), show.seat(1));
		map.expectNothing();
	}

	@Test
	void aDeclinedWebhookAnnouncesNothingTheFirstTimeAndFreeTheSecond() {
		SseClient map = mapOf(show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		String first = payAccepted(ana, reservation, SILENT_CARD);
		assertThat(webhook(first, "DECLINED")).hasStatusOk();
		map.expectNothing();

		String second = payAccepted(ana, reservation, SILENT_CARD);
		assertThat(webhook(second, "DECLINED")).hasStatusOk();

		expectSeats(map, show.zoneId(), "FREE", show.seat(0));
	}

	// ---------------------------------------------------------------- case 10: changes that announce nothing

	@Test
	void aReservationRejectedBecauseTheSeatIsTakenAnnouncesNothing() {
		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient map = mapOf(show.eventId());

		MvcTestResult rejected = reserve(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		assertProblem(rejected, 409, "SEATS_UNAVAILABLE");
		map.expectNothing();
	}

	@Test
	void extendingAReservationAnnouncesNothing() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient map = mapOf(show.eventId());

		assertThat(extend(ana, reservation)).hasStatusOk();

		map.expectNothing();
	}

	@Test
	void startingToPayAnnouncesNothing() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient map = mapOf(show.eventId());

		payAccepted(ana, reservation, SILENT_CARD);

		map.expectNothing();
	}

	@Test
	void aRequestThatFailsValidationAnnouncesNothing() {
		SseClient map = mapOf(show.eventId());

		assertProblem(reserve(ana, show.eventId(), seatsBody(show.zoneId())), 400, "INVALID_SELECTION");

		map.expectNothing();
	}

	// ---------------------------------------------------------------- case 11: general zone

	@Test
	void reservingPlacesAnnouncesHeldAndSold() {
		GeneralEvent party = generalEvent(10);
		SseClient map = mapOf(party.eventId());

		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		expectPlaces(map, party.zoneId(), 3, 0);
		map.expectNothing();
	}

	@Test
	void releasingPlacesAnnouncesNoneHeld() {
		GeneralEvent party = generalEvent(10);
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		SseClient map = mapOf(party.eventId());

		assertThat(release(ana, reservation)).hasStatus(204);

		expectPlaces(map, party.zoneId(), 0, 0);
	}

	@Test
	void payingPlacesAnnouncesNoneHeldAndTheseSoldWithNothingInBetween() {
		GeneralEvent party = generalEvent(10);
		SseClient map = mapOf(party.eventId());
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		expectPlaces(map, party.zoneId(), 3, 0);

		payAndSettle(ana, reservation);

		expectPlaces(map, party.zoneId(), 0, 3);
		map.expectNothing();
	}

	@Test
	void placesCountOtherBuyersHoldsAndSalesToo() {
		GeneralEvent party = generalEvent(10);
		buyPlaces(bob, party.eventId(), party.zoneId(), 2);
		SseClient map = mapOf(party.eventId());

		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));

		expectPlaces(map, party.zoneId(), 3, 2);
	}

	@Test
	void aRejectedReservationOfPlacesAnnouncesNothing() {
		GeneralEvent party = generalEvent(2);
		SseClient map = mapOf(party.eventId());

		assertProblem(reserve(ana, party.eventId(), quantityBody(party.zoneId(), 3)), 409, "ZONE_FULL");

		map.expectNothing();
	}

	// ---------------------------------------------------------------- case 12: other events

	@Test
	void aClientOfAnotherEventReceivesNothing() {
		SeatedEvent other = seatedEvent(3);
		SseClient mine = mapOf(show.eventId());
		SseClient elsewhere = mapOf(other.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(mine, show.zoneId(), "HELD", show.seat(0));
		elsewhere.expectNothing();
	}

	@Test
	void aClientOfAnotherEventInTheSameVenueAndZoneReceivesNothing() {
		SeatedEvent sibling = anotherEventInTheSameVenue(show);
		SseClient mine = mapOf(show.eventId());
		SseClient elsewhere = mapOf(sibling.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(mine, show.zoneId(), "HELD", show.seat(0));
		elsewhere.expectNothing();
	}

	@Test
	void eachEventReceivesOnlyItsOwnChangesWhenBothChange() {
		saleIsOver(show.eventId());
		SeatedEvent other = seatedEvent(3);
		saleIsOver(other.eventId());
		saleIsOpen(show.eventId());
		SseClient mine = mapOf(show.eventId());
		SseClient elsewhere = mapOf(other.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));
		saleIsOver(show.eventId());
		saleIsOpen(other.eventId());
		reserved(newBuyer(), other.eventId(), seatsBody(other.zoneId(), other.seat(2)));

		expectSeats(mine, show.zoneId(), "HELD", show.seat(1));
		expectSeats(elsewhere, other.zoneId(), "HELD", other.seat(2));
		mine.expectNothing();
		elsewhere.expectNothing();
	}

	// ---------------------------------------------------------------- case 13: several clients

	@Test
	void twoClientsOfTheSameEventReceiveTheSameMessage() {
		SseClient first = mapOf(show.eventId());
		SseClient second = mapOf(show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		Event one = first.next();
		Event two = second.next();
		assertSeats(one, show.zoneId(), "HELD", show.seat(0), show.seat(1));
		assertThat(two.name()).isEqualTo(one.name());
		assertThat(two.longs("$.seatIds")).containsExactlyInAnyOrderElementsOf(one.longs("$.seatIds"));
		assertThat(two.number("$.zoneId")).isEqualTo(one.number("$.zoneId"));
		assertThat(two.text("$.status")).isEqualTo(one.text("$.status"));
	}

	@Test
	void everyClientReceivesTheMessageExactlyOnce() {
		SseClient first = mapOf(show.eventId());
		SseClient second = mapOf(show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		first.next();
		second.next();
		first.expectNothing();
		second.expectNothing();
	}

	// ---------------------------------------------------------------- case 14: order

	@Test
	void severalReservationsInARowArriveInOrderOneEach() {
		SseClient map = mapOf(show.eventId());
		Buyer carol = newBuyer();

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));
		reserved(carol, show.eventId(), seatsBody(show.zoneId(), show.seat(2)));

		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		expectSeats(map, show.zoneId(), "HELD", show.seat(1));
		expectSeats(map, show.zoneId(), "HELD", show.seat(2));
		map.expectNothing();
	}

	@Test
	void reservingReleasingAndReservingAgainArriveInTheOrderTheyHappened() {
		SseClient map = mapOf(show.eventId());

		String first = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		assertThat(release(ana, first)).hasStatus(204);
		reserved(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		expectSeats(map, show.zoneId(), "FREE", show.seat(0));
		expectSeats(map, show.zoneId(), "HELD", show.seat(0));
		map.expectNothing();
	}

	@Test
	void aWholePurchaseArrivesInOrderHeldThenSold() {
		SseClient map = mapOf(show.eventId());

		buySeats(ana, show, 3, 4);

		expectSeats(map, show.zoneId(), "HELD", show.seat(3), show.seat(4));
		expectSeats(map, show.zoneId(), "SOLD", show.seat(3), show.seat(4));
		map.expectNothing();
	}

	// ---------------------------------------------------------------- closing

	@Test
	void aClientThatClosesItsConnectionDoesNotAffectTheOthers() {
		SseClient leaving = mapOf(show.eventId());
		SseClient staying = mapOf(show.eventId());
		leaving.close();

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));

		expectSeats(staying, show.zoneId(), "HELD", show.seat(0));
		assertThat(leaving.isOpen()).isFalse();
	}

}
