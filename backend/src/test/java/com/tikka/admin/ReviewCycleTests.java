package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Case 39: from a new event to a purchase. */
class ReviewCycleTests extends ManagementApiTest {

	@Test
	void anEventCreatedSentRejectedCorrectedResentAndApprovedCanBeReserved() {
		Person boss = admin();
		Person ana = buyer();
		Person organizer = person("BUYER");
		assertThat(post(boss, "/api/admin/organizers", "{\"email\": \"" + organizer.email() + "\"}")).hasStatusOk();
		Person host = login(organizer.email());
		Venue venue = newVenue();
		long[] seats = fixtures.seats(venue.seated(), "A", 3);

		long id = draft(host, validBody(venue).withName("Jazz night"));
		assertThat(post(host, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();
		assertThat(post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"Lower the prices\"}", id)).hasStatusOk();
		assertThat(put(host, "/api/organizer/events/{id}", validBody(venue).withName("Jazz night II").json(), id)).hasStatusOk();
		assertThat(post(host, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();
		assertThat(post(boss, "/api/admin/events/{id}/approve", null, id)).hasStatusOk();
		saleOpenedAt(id, Instant.now().minus(1, ChronoUnit.MINUTES));

		assertThat(statusOf(host, id)).isEqualTo("APPROVED");
		MvcTestResult detail = mvc.perform(mvc.get().uri("/api/events/{id}", id));
		assertThat(text(detail, "$.name")).isEqualTo("Jazz night II");
		assertThat(mvc.perform(withCsrf(mvc.post().uri("/api/events/{id}/checkout", id)).cookie(ana.session())))
				.hasStatusOk();
		MvcTestResult reservation = mvc.perform(withCsrf(mvc.post().uri("/api/events/{id}/reservations", id))
				.cookie(ana.session()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"zoneId\": %d, \"seatIds\": [%d, %d]}".formatted(venue.seated(), seats[0], seats[1])));
		assertThat(reservation).hasStatus(201);
	}

}
