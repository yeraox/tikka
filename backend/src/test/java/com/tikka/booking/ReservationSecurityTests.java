package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Who may use the reservation endpoints. */
class ReservationSecurityTests extends BookingApiTest {

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
	}

	@Test
	void reservingWithoutASessionIsUnauthorized() {
		var request = withCsrf(mvc.post().uri("/api/events/{id}/reservations", show.eventId()))
				.contentType(MediaType.APPLICATION_JSON).content(seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(mvc.perform(request), 401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void listingMyReservationsWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(mvc.get().uri("/api/reservations")), 401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void viewingAReservationWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(mvc.get().uri("/api/reservations/{id}", UUID.randomUUID())),
				401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void extendingAReservationWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(withCsrf(mvc.post().uri("/api/reservations/{id}/extend", UUID.randomUUID()))),
				401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void releasingAReservationWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(withCsrf(mvc.delete().uri("/api/reservations/{id}", UUID.randomUUID()))),
				401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void reservingWithASessionButWithoutACsrfTokenIsForbidden() {
		Buyer ana = newBuyer();

		var request = mvc.post().uri("/api/events/{id}/reservations", show.eventId()).cookie(ana.session())
				.contentType(MediaType.APPLICATION_JSON).content(seatsBody(show.zoneId(), show.seat(0)));

		assertProblem(mvc.perform(request), 403, "ACCESS_DENIED");
		assertThat(heldSeats(show.eventId(), show.zoneId())).isEmpty();
	}

	@Test
	void seatListAndAvailabilityArePublic() {
		assertThat(seatList(show.eventId(), show.zoneId())).hasStatusOk();
		assertThat(availability(show.eventId(), show.zoneId())).hasStatusOk();
	}

	@Test
	void reservingInAnEventThatDoesNotExistIsNotFound() {
		Buyer ana = newBuyer();

		assertProblem(reserve(ana, 987654321L, seatsBody(show.zoneId(), show.seat(0))), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void reservingInAnEventThatIsNotApprovedIsNotFound() {
		Buyer ana = newBuyer();
		Instant inAMonth = Instant.now().plus(30, ChronoUnit.DAYS);
		long draft = fixtures.event(show.venueId(), "Draft", "DRAFT", inAMonth, Instant.now().minus(1, ChronoUnit.DAYS));
		fixtures.eventZone(draft, show.zoneId(), "50.00", 3);

		assertProblem(reserve(ana, draft, seatsBody(show.zoneId(), show.seat(0))), 404, "EVENT_NOT_FOUND");
	}

}
