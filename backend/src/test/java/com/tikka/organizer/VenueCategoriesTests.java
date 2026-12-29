package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 136 and 137: what each kind of venue can host. */
class VenueCategoriesTests extends ManagementApiTest {

	private Person ana;

	private Venue venue;

	@BeforeEach
	void arrange() {
		ana = organizer();
		venue = newVenue();
	}

	private MvcTestResult create(String type, String category, boolean withTheFloor) {
		fixtures.venueType(venue.id(), type);
		Zone seats = new Zone(venue.seated(), "35.00", null);
		Zone floor = new Zone(venue.general(), "20.00", 300);
		EventBody body = validBody(venue).withCategory(category);
		return post(ana, "/api/organizer/events", (withTheFloor ? body.withZones(seats, floor) : body.withZones(seats)).json());
	}

	// Case 136
	@ParameterizedTest(name = "{1} in a {0}")
	@CsvSource({ "THEATRE, THEATRE", "THEATRE, DANCE", "CLUB, MUSIC", "FESTIVAL, MUSIC", "ROUND_ARENA, OTHER", "STADIUM, MUSIC", "ARENA, DANCE" })
	void theCategoriesOfTheVenueAreAccepted(String type, String category) {
		assertThat(create(type, category, true)).hasStatus(201);
	}

	@ParameterizedTest(name = "{1} in a {0}")
	@CsvSource({ "THEATRE, SPORT", "CLUB, SPORT", "FESTIVAL, SPORT", "STADIUM, THEATRE", "FESTIVAL, THEATRE", "ROUND_ARENA, SPORT" })
	void theOthersAreNot(String type, String category) {
		MvcTestResult result = create(type, category, false);

		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo("INVALID_CATEGORY");
	}

	@ParameterizedTest
	@ValueSource(strings = { "STADIUM", "THEATRE" })
	void theVenuesSayWhichOnesTheyHost(String type) {
		fixtures.venueType(venue.id(), type);

		MvcTestResult venues = get(ana, "/api/organizer/venues");
		List<List<String>> categories = list(venues, "$[?(@.id == " + venue.id() + ")].categories");
		List<String> types = list(venues, "$[?(@.id == " + venue.id() + ")].type");
		assertThat(types).containsExactly(type);
		assertThat(categories.getFirst().contains("SPORT")).isEqualTo(type.equals("STADIUM"));
	}

	// Case 137
	@ParameterizedTest
	@ValueSource(strings = { "STADIUM", "ARENA" })
	void aMatchIsPlayedOnTheFloorSoItIsNotSold(String type) {
		MvcTestResult result = create(type, "SPORT", true);

		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo("INVALID_ZONES");
		assertThat(create(type, "SPORT", false)).hasStatus(201);
	}

}
