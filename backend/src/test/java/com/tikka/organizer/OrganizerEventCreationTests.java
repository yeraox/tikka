package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 7 to 12: the venues, creating drafts, validation, and listing them. */
class OrganizerEventCreationTests extends ManagementApiTest {

	private Person ana;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		venue = newVenue();
	}

	private void assertRejected(com.tikka.ManagementApiTest.EventBody body, String code) {
		MvcTestResult result = post(ana, "/api/organizer/events", body.json());
		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo(code);
		assertThat(ids(get(ana, "/api/organizer/events"))).as("nothing was created").isEmpty();
	}

	// ---------------------------------------------------------------- case 7

	@Test
	void venuesAreListedWithTheirZonesAndTypes() {
		MvcTestResult venues = get(ana, "/api/organizer/venues");

		assertThat(venues).hasStatusOk();
		assertThat(ids(venues)).contains(venue.id());
		assertThat(this.<Number>list(venues, "$[?(@.id==" + venue.id() + ")].zones[*].id").stream().map(Number::longValue))
				.containsExactlyInAnyOrder(venue.seated(), venue.general());
		assertThat(this.<String>list(venues, "$[?(@.id==" + venue.id() + ")].zones[*].type"))
				.containsExactlyInAnyOrder("SEATED", "GENERAL");
		assertThat(this.<String>list(venues, "$[?(@.id==" + venue.id() + ")].zones[*].name"))
				.containsExactlyInAnyOrder("Platea", "Pista");
	}

	// ---------------------------------------------------------------- case 8

	@Test
	void aValidEventIsCreatedAsMyDraftWithItsZonesPricesAndCapacities() {
		var body = validBody(venue).withName("Noche de jazz").withLimit(6);

		MvcTestResult created = post(ana, "/api/organizer/events", body.json());

		assertThat(created).hasStatus(201);
		assertThat(text(created, "$.status")).isEqualTo("DRAFT");
		assertThat(text(created, "$.name")).isEqualTo("Noche de jazz");
		assertThat(longOf(created, "$.venueId")).isEqualTo(venue.id());
		assertThat(Instant.parse(text(created, "$.startsAt"))).isEqualTo(body.startsAt());
		assertThat(Instant.parse(text(created, "$.saleOpensAt"))).isEqualTo(body.saleOpensAt());
		assertThat(longOf(created, "$.purchaseLimit")).isEqualTo(6);
		assertThat(body(created)).contains("\"rejectionReason\":null");
		assertThat(this.<String>list(created, "$.zones[?(@.zoneId==" + venue.seated() + ")].price")).containsExactly("35.00");
		assertThat(this.<String>list(created, "$.zones[?(@.zoneId==" + venue.general() + ")].price")).containsExactly("20.00");
		assertThat(this.<Number>list(created, "$.zones[?(@.zoneId==" + venue.general() + ")].capacity").get(0).intValue())
				.isEqualTo(300);
		assertThat(this.<String>list(created, "$.zones[?(@.zoneId==" + venue.seated() + ")].type")).containsExactly("SEATED");
		assertThat(this.<String>list(created, "$.zones[?(@.zoneId==" + venue.seated() + ")].zoneName")).containsExactly("Platea");

		long id = longOf(created, "$.id");
		assertThat(ids(get(ana, "/api/organizer/events"))).containsExactly(id);
		assertThat(text(get(ana, "/api/organizer/events/{id}", id), "$.status")).isEqualTo("DRAFT");
	}

	// ---------------------------------------------------------------- case 9

	@Test
	void anEmptyNameIsRejected() {
		assertRejected(validBody(venue).withName(""), "VALIDATION_ERROR");
	}

	@Test
	void aNameOfMoreThan150CharactersIsRejected() {
		assertRejected(validBody(venue).withName("x".repeat(151)), "VALIDATION_ERROR");
	}

	@Test
	void aNameOfExactly150CharactersIsAccepted() {
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withName("x".repeat(150)).json())).hasStatus(201);
	}

	// Phase 11, case 87
	@Test
	void aCapacityAboveOneHundredThousandIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.general(), "20.00", 100_001)), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withZones(new Zone(venue.general(), "20.00", Integer.MAX_VALUE)), "VALIDATION_ERROR");
		assertThat(post(ana, "/api/organizer/events",
				validBody(venue).withZones(new Zone(venue.general(), "20.00", 100_000)).json())).hasStatus(201);
	}

	// Phase 11, case 94
	@Test
	void aNameWithANullCharacterIsRejected() {
		assertRejected(validBody(venue).withName("Noche\\u0000de jazz"), "VALIDATION_ERROR");
	}

	// Phase 11, case 94
	@Test
	void datesOutOfAnyCalendarAreRejected() {
		Instant far = Instant.parse("+300000-01-01T20:00:00Z");
		assertRejected(validBody(venue).withStartsAt(far), "INVALID_DATES");
		assertRejected(validBody(venue).withStartsAt(far).withSaleOpensAt(far.minus(5, ChronoUnit.HOURS)), "INVALID_DATES");
		assertRejected(validBody(venue).withStartsAt(Instant.MIN), "INVALID_DATES");
		assertRejected(validBody(venue).withSaleOpensAt(Instant.parse("-300000-01-01T20:00:00Z")), "INVALID_DATES");
	}

	@Test
	void missingDatesAreRejected() {
		assertRejected(validBody(venue).withStartsAt(null), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withSaleOpensAt(null), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withSale(validBody(venue).saleOpensAt(), null), "VALIDATION_ERROR");
	}

	// Phase 11, case 35
	@Test
	void theSaleClosesAfterOpeningAndAtLeastOneHourBeforeTheEvent() {
		Instant starts = Instant.parse("2031-05-10T20:00:00Z");
		var body = validBody(venue).withStartsAt(starts);

		assertRejected(body.withSale(Instant.parse("2031-05-10T17:30:00Z"), Instant.parse("2031-05-10T17:30:00Z")), "INVALID_DATES");
		assertRejected(body.withSale(Instant.parse("2031-05-10T17:30:00Z"), Instant.parse("2031-05-10T16:30:00Z")), "INVALID_DATES");
		assertRejected(body.withSale(Instant.parse("2031-05-10T17:30:00Z"), Instant.parse("2031-05-10T19:00:01Z")), "INVALID_DATES");
		MvcTestResult justInTime = post(ana, "/api/organizer/events",
				body.withSale(Instant.parse("2031-05-10T17:30:00Z"), Instant.parse("2031-05-10T19:00:00Z")).json());
		assertThat(justInTime).hasStatus(201);
		assertThat(text(justInTime, "$.saleClosesAt")).isEqualTo("2031-05-10T19:00:00Z");
	}

	// Case 66
	@Test
	void theSaleLastsTwoHoursAtMost() {
		var body = validBody(venue).withStartsAt(Instant.parse("2031-05-10T20:00:00Z"));
		Instant opens = Instant.parse("2031-05-01T08:00:00Z");

		assertRejected(body.withSale(opens, Instant.parse("2031-05-01T10:01:00Z")), "SALE_TOO_LONG");
		assertRejected(body.withSale(opens, Instant.parse("2031-05-01T10:00:01Z")), "SALE_TOO_LONG");
		MvcTestResult twoHours = post(ana, "/api/organizer/events",
				body.withSale(opens, Instant.parse("2031-05-01T10:00:00Z")).json());
		assertThat(twoHours).hasStatus(201);
		assertThat(text(twoHours, "$.saleClosesAt")).isEqualTo("2031-05-01T10:00:00Z");
	}

	@Test
	void aMissingNameOrLimitOrVenueIsRejected() {
		assertRejected(validBody(venue).withName(null), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withLimit(null), "VALIDATION_ERROR");
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withVenue(0).json())).hasStatus(400);
	}

	@Test
	void aPurchaseLimitOutsideOneToTenIsRejected() {
		assertRejected(validBody(venue).withLimit(0), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withLimit(11), "VALIDATION_ERROR");
	}

	@Test
	void theLimitsOfOneAndTenAreAccepted() {
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withLimit(1).json())).hasStatus(201);
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withLimit(10).json())).hasStatus(201);
	}

	@Test
	void aMissingOrNegativePriceIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), null, null)), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), "-1.00", null)), "VALIDATION_ERROR");
	}

	@Test
	void aFreePriceIsRejectedAndOneCentIsAccepted() {
		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), "0.00", null)), "VALIDATION_ERROR");
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withZones(new Zone(venue.seated(), "0.01", null)).json()))
				.hasStatus(201);
	}

	@Test
	void anEventWithoutZonesIsRejected() {
		assertRejected(validBody(venue).withZones(List.of()), "VALIDATION_ERROR");
		assertRejected(validBody(venue).withZones((List<Zone>) null), "VALIDATION_ERROR");
	}

	@Test
	void aVenueThatDoesNotExistIsRejected() {
		assertRejected(validBody(venue).withVenue(venue.id() + 1000), "INVALID_VENUE");
	}

	@Test
	void aZoneOfAnotherVenueIsRejected() {
		Venue other = newVenue();

		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), "35.00", null),
				new Zone(other.seated(), "35.00", null)), "INVALID_ZONES");
	}

	@Test
	void aRepeatedZoneIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), "35.00", null),
				new Zone(venue.seated(), "40.00", null)), "INVALID_ZONES");
	}

	@Test
	void aNumberedZoneWithCapacityIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.seated(), "35.00", 100)), "INVALID_ZONES");
	}

	@Test
	void aGeneralZoneWithoutCapacityOrWithZeroIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.general(), "20.00", null)), "INVALID_ZONES");
		assertRejected(validBody(venue).withZones(new Zone(venue.general(), "20.00", 0)), "INVALID_ZONES");
	}

	@Test
	void aZoneThatDoesNotExistIsRejected() {
		assertRejected(validBody(venue).withZones(new Zone(venue.general() + 1000, "20.00", 10)), "INVALID_ZONES");
	}

	@Test
	void saleOpeningNotBeforeTheStartOfTheEventIsRejected() {
		Instant moment = Instant.now().plus(40, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

		assertRejected(validBody(venue).withStartsAt(moment).withSaleOpensAt(moment), "INVALID_DATES");
		assertRejected(validBody(venue).withStartsAt(moment).withSaleOpensAt(moment.plusSeconds(1)), "INVALID_DATES");
	}

	// ---------------------------------------------------------------- case 10

	@Test
	void aDraftIsNotInThePublicCatalog() {
		long id = draft(ana, venue);

		assertThat(isInPublicCatalog(id)).isFalse();
		assertThat(ids(mvc.perform(mvc.get().uri("/api/events")))).doesNotContain(id);
	}

	// ---------------------------------------------------------------- case 11

	@Test
	void myListHasMyEventsOfAnyStatusAndNoOneElsesAndTheDetailWorks() {
		Person other = organizer();
		long mine = draft(ana, venue);
		long review = inReview(ana, venue);
		long theirs = draft(other, newVenue());

		MvcTestResult list = get(ana, "/api/organizer/events");

		assertThat(ids(list)).containsExactlyInAnyOrder(mine, review);
		assertThat(ids(get(other, "/api/organizer/events"))).containsExactly(theirs);
		assertThat(this.<String>list(list, "$[?(@.id==" + review + ")].status")).containsExactly("IN_REVIEW");
	}

	// ---------------------------------------------------------------- case 12

	@Test
	void theDetailOfMyEventWorks() {
		long id = draft(ana, venue);

		MvcTestResult detail = get(ana, "/api/organizer/events/{id}", id);

		assertThat(detail).hasStatusOk();
		assertThat(longOf(detail, "$.id")).isEqualTo(id);
		assertThat(text(detail, "$.venueName")).startsWith("Venue ");
		assertThat(this.<Object>list(detail, "$.zones")).hasSize(2);
	}

	// Phase 11, case 99: names that are seen as nothing, that break the line or that turn the text around them
	@ParameterizedTest
	@ValueSource(strings = { "\\u00a0", "\\u200b\\u200b", "\\u2800\\u3164", "Noche\\nde jazz", "\\u202eabc", "Jazz\\u2066" })
	void aNameThatCannotBeReadIsRejected(String name) {
		assertRejected(validBody(venue).withName(name), "VALIDATION_ERROR");
	}

	@Test
	void aNameWithAccentsAndEmojiIsAccepted() {
		assertThat(post(ana, "/api/organizer/events", validBody(venue).withName("Ópera 日本 👩\u200d🎤 ¡ya!").json())).hasStatus(201);
	}

}
