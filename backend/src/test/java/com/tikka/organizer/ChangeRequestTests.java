package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 141, 142 and 145: changes to an approved event are asked for, with a reason. */
class ChangeRequestTests extends ManagementApiTest {

	private static final String CHANGES = "/api/organizer/events/{id}/changes";

	private Person ana;

	private Person boss;

	private Venue venue;

	private EventBody body;

	private long event;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
		body = validBody(venue);
		event = approved(ana, boss, body);
	}

	private String change(String name, String price, String reason, Instant... starts) {
		String dates = String.join(", ", java.util.Arrays.stream(starts).map(s -> "\"" + s + "\"").toList());
		return """
				{"name": "%s", "starts": [%s], "reason": "%s",
				 "prices": [{"zoneId": %d, "price": "%s"}, {"zoneId": %d, "price": "20.00"}]}"""
				.formatted(name, dates, reason, venue.seated(), price, venue.general());
	}

	private Instant later() {
		return body.startsAt().plus(5, ChronoUnit.HOURS);
	}

	private void ask() {
		assertThat(post(ana, CHANGES, change("Nuevo nombre", "40.00", "The singer is ill", later()), event)).hasStatusOk();
	}

	private MvcTestResult mine() {
		return get(ana, "/api/organizer/events/{id}", event);
	}

	private void assertRefused(MvcTestResult result, int status, String code) {
		assertThat(result).hasStatus(status);
		assertThat(code(result)).isEqualTo(code);
	}

	// Case 141
	@Test
	void untilItIsDecidedWhatWasApprovedStands() {
		ask();

		MvcTestResult result = mine();
		assertThat(text(result, "$.name")).isEqualTo(body.name());
		assertThat(text(result, "$.change.status")).isEqualTo("PENDING");
		assertThat(text(result, "$.change.name")).isEqualTo("Nuevo nombre");
		assertThat(text(result, "$.change.reason")).isEqualTo("The singer is ill");
		assertThat(text(get(ANONYMOUS, "/api/events/{id}", event), "$.name")).isEqualTo(body.name());
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "   " })
	void theReasonIsMandatory(String reason) {
		assertThat(post(ana, CHANGES, change("Nuevo", "40.00", reason, later()), event)).hasStatus(400);
	}

	@Test
	void onlyOneAtATimeAndItCanBeWithdrawn() {
		ask();
		assertRefused(post(ana, CHANGES, change("Otro", "40.00", "Why", later()), event), 409, "CHANGE_PENDING");

		assertThat(delete(ana, CHANGES, event)).hasStatusOk();

		assertThat(post(ana, CHANGES, change("Otro", "40.00", "Why", later()), event)).hasStatusOk();
	}

	@Test
	void notOnceTheSaleHasOpened() {
		saleOpenedAt(event, Instant.now().minus(1, ChronoUnit.MINUTES));

		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", later()), event), 409, "CHANGE_NOT_ALLOWED");
	}

	@Test
	void notInASaleThatOpensAgain() {
		saleOpenedAt(event, Instant.now().minus(3, ChronoUnit.HOURS));
		String window = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}".formatted(body.saleOpensAt(), body.saleClosesAt());
		assertThat(post(ana, "/api/organizer/events/{id}/reopen", window, event)).hasStatusOk();

		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", later()), event), 409, "CHANGE_NOT_ALLOWED");
	}

	@Test
	void notInTheLastTwoDays() {
		Instant opens = Instant.now().plus(2, ChronoUnit.HOURS);
		fixtures.saleWindow(event, opens, opens.plus(1, ChronoUnit.HOURS));
		jdbc.update("UPDATE event SET starts_at = now() + interval '47 hours' WHERE id = ?", event);

		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", later()), event), 409, "CHANGE_NOT_ALLOWED");
	}

	@Test
	void aDraftIsEditedInsteadAndTheEventOfAnotherIsNotFound() {
		long draft = draft(ana, validBody(newVenue()));

		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", later()), draft), 409, "CHANGE_NOT_ALLOWED");
		assertRefused(post(organizer(), CHANGES, change("Nuevo", "40.00", "Why", later()), event), 404, "EVENT_NOT_FOUND");
	}

	@Test
	void theDatesAreAsManyAsTheFunctionsAndThePricesThoseOfItsZones() {
		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", later(), later().plus(2, ChronoUnit.DAYS)), event), 400, "INVALID_FUNCTIONS");
		String unknownZone = change("Nuevo", "40.00", "Why", later()).replace("\"zoneId\": " + venue.seated(), "\"zoneId\": 999999");
		assertRefused(post(ana, CHANGES, unknownZone, event), 400, "INVALID_ZONES");
	}

	@Test
	void theNewDateLeavesTheSaleItsHourToo() {
		assertRefused(post(ana, CHANGES, change("Nuevo", "40.00", "Why", body.saleClosesAt()), event), 400, "INVALID_DATES");
	}

	// Case 142
	@Test
	void acceptingItAppliesItWhole() {
		ask();
		assertThat((List<?>) list(get(boss, "/api/admin/changes"), "$[?(@.id == " + event + ")]")).hasSize(1);

		assertThat(post(boss, "/api/admin/events/{id}/changes/accept", null, event)).hasStatusOk();

		MvcTestResult now = get(ANONYMOUS, "/api/events/{id}", event);
		assertThat(text(now, "$.name")).isEqualTo("Nuevo nombre");
		assertThat(text(now, "$.startsAt")).isEqualTo(later().toString());
		assertThat((List<?>) list(now, "$.zones[?(@.price == 40.0)]")).hasSize(1);
		assertThat(text(mine(), "$.change.status")).isEqualTo("ACCEPTED");
		assertThat((List<?>) list(get(boss, "/api/admin/changes"), "$[?(@.id == " + event + ")]")).isEmpty();
	}

	@Test
	void ifTheVenueIsTakenMeanwhileItIsNotAccepted() {
		ask();
		approved(ana, boss, validBody(venue).withStartsAt(body.startsAt().plus(8, ChronoUnit.HOURS)));

		assertRefused(post(boss, "/api/admin/events/{id}/changes/accept", null, event), 409, "VENUE_BUSY");
		assertThat(text(mine(), "$.name")).isEqualTo(body.name());
	}

	@Test
	void ifTheSaleOpensMeanwhileItIsNotAccepted() {
		ask();
		saleOpenedAt(event, Instant.now().minus(1, ChronoUnit.MINUTES));

		assertRefused(post(boss, "/api/admin/events/{id}/changes/accept", null, event), 409, "CHANGE_NOT_ALLOWED");
	}

	@Test
	void rejectingItSaysWhyAndChangesNothing() {
		ask();

		assertThat(post(boss, "/api/admin/events/{id}/changes/reject", "{\"reason\": \"Too late\"}", event)).hasStatusOk();

		MvcTestResult result = mine();
		assertThat(text(result, "$.name")).isEqualTo(body.name());
		assertThat(text(result, "$.change.status")).isEqualTo("REJECTED");
		assertThat(text(result, "$.change.answer")).isEqualTo("Too late");
		assertRefused(post(boss, "/api/admin/events/{id}/changes/accept", null, event), 409, "INVALID_STATE");
	}

	// Case 145
	@Test
	void theHistoryKeepsEverythingThatHappened() {
		long id = inReview(ana, validBody(newVenue()));
		post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"Wrong prices\"}", id);
		post(ana, "/api/organizer/events/{id}/submit", null, id);
		post(ana, "/api/organizer/events/{id}/withdraw", null, id);
		post(ana, "/api/organizer/events/{id}/submit", null, id);
		post(boss, "/api/admin/events/{id}/approve", null, id);

		MvcTestResult detail = get(boss, "/api/admin/events/{id}", id);
		List<String> actions = list(detail, "$.history[*].action");
		assertThat(actions).containsExactly("SUBMITTED", "REJECTED", "SUBMITTED", "WITHDRAWN", "SUBMITTED", "APPROVED");
		assertThat(text(detail, "$.history[1].reason")).isEqualTo("Wrong prices");
		assertThat(text(detail, "$.history[1].by")).isEqualTo(boss.email());
	}

}
