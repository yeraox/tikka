package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.tikka.PaymentApiTest;

/**
 * The availability of a whole event counts each zone on its own: taking places in one zone changes
 * neither the other zones of the event nor the same zone in another event. The catalogue only says
 * SOLD_OUT when no zone has anything left. {@link EventAvailabilityTests} covers an event with a
 * single seated zone.
 */
class ZoneByZoneAvailabilityTests extends PaymentApiTest {

	private long venue;

	private long stalls;

	private long balcony;

	private long floor;

	private long[] stallSeats;

	private long[] balconySeats;

	/** Stalls (5 seats), balcony (3 seats) and floor (10 places). */
	private long show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		venue = fixtures.venue("Teatro Sur");
		stalls = fixtures.zone(venue, "Stalls", "SEATED");
		balcony = fixtures.zone(venue, "Balcony", "SEATED");
		floor = fixtures.zone(venue, "Floor", "GENERAL");
		stallSeats = fixtures.seats(stalls, "A", 5);
		balconySeats = fixtures.seats(balcony, "A", 3);
		show = eventWithTheThreeZones("Show");
		ana = newBuyer();
		bob = newBuyer();
	}

	private long eventWithTheThreeZones(String name) {
		long event = fixtures.approvedEvent(venue, name, 30);
		fixtures.eventZone(event, stalls, "50.00", null);
		fixtures.eventZone(event, balcony, "40.00", null);
		fixtures.eventZone(event, floor, "20.00", 10);
		return event;
	}

	/** Checks the zone in the availability of the whole event and in its own, against the same numbers. */
	private void assertZone(long eventId, long zoneId, int capacity, int available) {
		MvcTestResult all = mvc.get().uri("/api/events/{id}/availability", eventId).exchange();
		assertThat(all).hasStatusOk();
		String zone = "$[?(@.zoneId == %d)]".formatted(zoneId);
		assertThat(longs(all, zone + ".capacity")).as("capacity of zone %d in the event", zoneId)
				.containsExactly((long) capacity);
		assertThat(longs(all, zone + ".available")).as("available of zone %d in the event", zoneId)
				.containsExactly((long) available);

		MvcTestResult single = availability(eventId, zoneId);
		assertThat(single).hasStatusOk();
		assertThat(number(single, "$.capacity")).as("capacity of zone %d on its own", zoneId).isEqualTo(capacity);
		assertThat(number(single, "$.available")).as("available of zone %d on its own", zoneId).isEqualTo(available);
	}

	private void assertSaleState(String eventName, String state) {
		MvcTestResult list = mvc.get().uri("/api/events").exchange();
		assertThat(list).hasStatusOk();
		assertThat(texts(list, "$[?(@.name == '%s')].saleState".formatted(eventName))).containsExactly(state);
	}

	// ---------------------------------------------------------------- availability

	@Test
	void everyZoneStartsWithAllItsPlacesAndAppearsOnce() {
		MvcTestResult all = mvc.get().uri("/api/events/{id}/availability", show).exchange();

		assertThat(longs(all, "$[*].zoneId")).containsExactlyInAnyOrder(stalls, balcony, floor);
		assertZone(show, stalls, 5, 5);
		assertZone(show, balcony, 3, 3);
		assertZone(show, floor, 10, 10);
	}

	@Test
	void heldSeatsAreOnlyMissingFromTheirZone() {
		reserved(ana, show, seatsBody(stalls, stallSeats[0], stallSeats[1]));

		assertZone(show, stalls, 5, 3);
		assertZone(show, balcony, 3, 3);
		assertZone(show, floor, 10, 10);
	}

	@Test
	void soldSeatsAreOnlyMissingFromTheirZone() {
		payAndSettle(ana, reserved(ana, show, seatsBody(stalls, stallSeats[0], stallSeats[1])));

		assertZone(show, stalls, 5, 3);
		assertZone(show, balcony, 3, 3);
		assertZone(show, floor, 10, 10);
	}

	@Test
	void generalPlacesAreOnlyMissingFromTheirZone() {
		payAndSettle(ana, reserved(ana, show, quantityBody(floor, 3)));
		reserved(bob, show, quantityBody(floor, 1));

		assertZone(show, stalls, 5, 5);
		assertZone(show, balcony, 3, 3);
		assertZone(show, floor, 10, 6);
	}

	@Test
	void heldAndSoldPlacesInEveryZoneAreCountedSeparately() {
		payAndSettle(ana, reserved(ana, show, seatsBody(stalls, stallSeats[0], stallSeats[1], stallSeats[2])));
		reserved(newBuyer(), show, seatsBody(stalls, stallSeats[3]));
		payAndSettle(bob, reserved(bob, show, seatsBody(balcony, balconySeats[0])));
		reserved(newBuyer(), show, seatsBody(balcony, balconySeats[1]));
		reserved(newBuyer(), show, quantityBody(floor, 4));

		assertZone(show, stalls, 5, 1);
		assertZone(show, balcony, 3, 1);
		assertZone(show, floor, 10, 6);
	}

	@Test
	void releasedSeatsReturnToTheirZoneOnly() {
		String anas = reserved(ana, show, seatsBody(stalls, stallSeats[0], stallSeats[1]));
		reserved(bob, show, seatsBody(balcony, balconySeats[0]));
		assertZone(show, stalls, 5, 3);
		assertZone(show, balcony, 3, 2);

		assertThat(release(ana, anas).getResponse().getStatus()).isBetween(200, 299);

		assertZone(show, stalls, 5, 5);
		assertZone(show, balcony, 3, 2);
		assertZone(show, floor, 10, 10);
	}

	@Test
	void theSameZonesInAnotherEventKeepAllTheirPlaces() {
		long secondNight = eventWithTheThreeZones("Second night");
		payAndSettle(ana, reserved(ana, show, seatsBody(stalls, stallSeats[0], stallSeats[1])));
		reserved(bob, show, seatsBody(balcony, balconySeats[0]));

		assertZone(show, stalls, 5, 3);
		assertZone(show, balcony, 3, 2);
		assertZone(secondNight, stalls, 5, 5);
		assertZone(secondNight, balcony, 3, 3);
		assertZone(secondNight, floor, 10, 10);
	}

	// ---------------------------------------------------------------- catalogue

	@Test
	void anEventWithTwoSeatedZonesIsSoldOutOnlyWhenBothAreTaken() {
		long left = fixtures.zone(venue, "Left box", "SEATED");
		long right = fixtures.zone(venue, "Right box", "SEATED");
		long[] leftSeats = fixtures.seats(left, "A", 2);
		long[] rightSeats = fixtures.seats(right, "A", 2);
		long recital = fixtures.approvedEvent(venue, "Recital", 30);
		fixtures.eventZone(recital, left, "50.00", null);
		fixtures.eventZone(recital, right, "50.00", null);
		assertSaleState("Recital", "ON_SALE");

		payAndSettle(ana, reserved(ana, recital, seatsBody(left, leftSeats)));

		assertZone(recital, left, 2, 0);
		assertZone(recital, right, 2, 2);
		assertSaleState("Recital", "ON_SALE");

		payAndSettle(bob, reserved(bob, recital, seatsBody(right, rightSeats)));

		assertZone(recital, left, 2, 0);
		assertZone(recital, right, 2, 0);
		assertSaleState("Recital", "SOLD_OUT");
	}

	@Test
	void anEventWithSeatsAndGeneralPlacesIsSoldOutWhileBothAreHeldAndBackOnSaleWhenOneIsReleased() {
		long box = fixtures.zone(venue, "Box", "SEATED");
		long[] boxSeats = fixtures.seats(box, "A", 2);
		long gig = fixtures.approvedEvent(venue, "Gig", 30);
		fixtures.eventZone(gig, box, "50.00", null);
		fixtures.eventZone(gig, floor, "20.00", 2);

		String anas = reserved(ana, gig, seatsBody(box, boxSeats));
		assertSaleState("Gig", "ON_SALE");

		reserved(bob, gig, quantityBody(floor, 2));
		assertSaleState("Gig", "SOLD_OUT");

		assertThat(release(ana, anas).getResponse().getStatus()).isBetween(200, 299);
		assertZone(gig, box, 2, 2);
		assertZone(gig, floor, 2, 0);
		assertSaleState("Gig", "ON_SALE");
	}

}
