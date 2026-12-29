package com.tikka.organizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

import com.jayway.jsonpath.JsonPath;
import com.tikka.ManagementApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, cases 125 to 129: an event with several functions (dates) is one event, with one sale. */
class SeveralFunctionsTests extends ManagementApiTest {

	private Person ana;

	private Person boss;

	private Venue venue;

	private EventBody body;

	@BeforeEach
	void arrange() {
		ana = organizer();
		boss = admin();
		venue = newVenue();
		body = validBody(venue);
	}

	private Instant days(long days) {
		return body.startsAt().plus(days, ChronoUnit.DAYS);
	}

	private Instant minutes(long minutes) {
		return body.startsAt().plus(minutes, ChronoUnit.MINUTES);
	}

	private List<Long> functionsOf(long id) {
		List<Number> ids = list(get(ana, "/api/organizer/events/{id}", id), "$.functions[*].id");
		return ids.stream().map(Number::longValue).toList();
	}

	private void assertRejected(EventBody wrong, String code) {
		MvcTestResult result = post(ana, "/api/organizer/events", wrong.json());
		assertThat(result).hasStatus(400);
		assertThat(code(result)).isEqualTo(code);
	}

	// Case 125
	@Test
	void theFunctionsAreKeptInOrderWhateverTheOrderTheyComeIn() {
		long id = draft(ana, body.withOtherDates(days(2), days(-1)));

		MvcTestResult event = get(ana, "/api/organizer/events/{id}", id);
		assertThat(text(event, "$.startsAt")).isEqualTo(days(-1).toString());
		List<String> dates = list(event, "$.functions[*].startsAt");
		assertThat(dates).containsExactly(days(-1).toString(), days(0).toString(), days(2).toString());
	}

	@Test
	void anEventWithOneDateHasOneFunctionWhichIsItself() {
		long id = draft(ana, body);

		assertThat(functionsOf(id)).containsExactly(id);
	}

	@Test
	void tenFunctionsAreTheMost() {
		Instant[] nine = IntStream.rangeClosed(1, 9).mapToObj(this::days).toArray(Instant[]::new);
		Instant[] ten = IntStream.rangeClosed(1, 10).mapToObj(this::days).toArray(Instant[]::new);

		assertThat(functionsOf(draft(ana, body.withOtherDates(nine)))).hasSize(10);
		assertThat(post(ana, "/api/organizer/events", body.withOtherDates(ten).json())).hasStatus(400);
	}

	@Test
	void functionsLeaveHalfAnHourBetweenThem() {
		assertRejected(body.withDuration(90).withOtherDates(minutes(0)), "INVALID_FUNCTIONS");
		assertRejected(body.withDuration(90).withOtherDates(minutes(119)), "INVALID_FUNCTIONS");

		assertThat(post(ana, "/api/organizer/events", body.withDuration(90).withOtherDates(minutes(120)).json())).hasStatus(201);
	}

	@Test
	void theSaleClosesAnHourBeforeTheFirstFunction() {
		Instant first = body.saleClosesAt().plus(59, ChronoUnit.MINUTES);

		assertRejected(body.withOtherDates(first), "INVALID_DATES");
	}

	@Test
	void editingADraftReplacesItsFunctions() {
		long id = draft(ana, body.withOtherDates(days(1), days(2)));

		assertThat(put(ana, "/api/organizer/events/{id}", body.withOtherDates(days(3)).json(), id)).hasStatusOk();

		List<String> dates = list(get(ana, "/api/organizer/events/{id}", id), "$.functions[*].startsAt");
		assertThat(dates).containsExactly(days(0).toString(), days(3).toString());
	}

	// Case 126
	@ParameterizedTest(name = "{0} functions: {1} minutes")
	@CsvSource({ "1, 120", "2, 150", "3, 180", "5, 240", "10, 240" })
	void theMoreFunctionsTheLongerTheSale(int functions, long longest) {
		Instant[] others = IntStream.range(1, functions).mapToObj(this::days).toArray(Instant[]::new);
		EventBody event = body.withOtherDates(others);
		Instant opens = body.saleOpensAt();

		assertThat(post(ana, "/api/organizer/events", event.withSale(opens, opens.plus(longest, ChronoUnit.MINUTES)).json())).hasStatus(201);
		assertRejected(event.withSale(opens, opens.plus(longest, ChronoUnit.MINUTES).plusSeconds(1)), "SALE_TOO_LONG");
	}

	// Case 127
	@Test
	void itIsOneEventInEveryList() {
		long id = inReview(ana, body.withOtherDates(days(1), days(2)));

		List<Number> reviewed = list(get(boss, "/api/admin/events"), "$[?(@.name == '" + body.name() + "')].id");
		assertThat(reviewed).extracting(Number::longValue).containsExactly(id);
		assertThat(ids(get(ana, "/api/organizer/events"))).containsExactly(id);

		assertThat(post(boss, "/api/admin/events/{id}/approve", null, id)).hasStatusOk();
		List<Object> cards = list(get(ANONYMOUS, "/api/events"), "$[?(@.name == '" + body.name() + "')]");
		assertThat(cards).hasSize(1);
		assertThat((Object) JsonPath.read(cards.getFirst(), "$.functions")).isEqualTo(3);
	}

	@Test
	void theSalesOfEveryFunctionAreAddedUp() {
		long id = approved(ana, boss, body.withOtherDates(days(1)));
		List<Long> functions = functionsOf(id);
		fixtures.order(buyer().id(), functions.get(0), venue.general(), 2, "PAID");
		fixtures.order(buyer().id(), functions.get(1), venue.general(), 3, "PAID");

		MvcTestResult event = get(ana, "/api/organizer/events/{id}", id);
		assertThat(longOf(event, "$.sales.sold")).isEqualTo(5);
		assertThat(longOf(event, "$.sales.capacity")).isEqualTo(600);
		List<Integer> each = list(event, "$.functions[*].sold");
		assertThat(each).containsExactly(2, 3);
	}

	@Test
	void theCardIsThatOfTheNextFunctionToCome() {
		long id = approved(ana, boss, body.withOtherDates(days(1)));
		jdbc.update("UPDATE event SET starts_at = now() - interval '1 hour' WHERE id = ?", id);

		List<String> dates = list(get(ANONYMOUS, "/api/events"), "$[?(@.name == '" + body.name() + "')].startsAt");
		assertThat(dates).containsExactly(days(1).toString());
	}

	@Test
	void thePublicPageOfAnyFunctionListsThemAll() {
		List<Long> functions = functionsOf(approved(ana, boss, body.withOtherDates(days(1))));

		for (long function : functions) {
			List<Number> listed = list(get(ANONYMOUS, "/api/events/{id}", function), "$.functions[*].id");
			assertThat(listed).extracting(Number::longValue).containsExactlyElementsOf(functions);
		}
	}

	// Case 128
	@Test
	void whatIsDoneToTheEventIsDoneToItsFunctions() {
		long id = inReview(ana, body.withOtherDates(days(1)));
		long second = functionsOf(id).get(1);
		assertThat(isInPublicCatalog(second)).isFalse();

		assertThat(post(ana, "/api/organizer/events/{id}/withdraw", null, id)).hasStatusOk();
		assertThat(post(ana, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();
		assertThat(post(boss, "/api/admin/events/{id}/reject", "{\"reason\": \"No\"}", id)).hasStatusOk();
		assertThat(post(ana, "/api/organizer/events/{id}/submit", null, id)).hasStatusOk();
		assertThat(post(boss, "/api/admin/events/{id}/approve", null, id)).hasStatusOk();

		assertThat(isInPublicCatalog(second)).isTrue();
	}

	@Test
	void aSecondFunctionIsNotAnEventOfItsOwn() {
		long id = draft(ana, body.withOtherDates(days(1)));
		long second = functionsOf(id).get(1);

		assertThat(get(ana, "/api/organizer/events/{id}", second)).hasStatus(404);
		assertThat(delete(ana, "/api/organizer/events/{id}", second)).hasStatus(404);
		assertThat(post(ana, "/api/organizer/events/{id}/submit", null, second)).hasStatus(404);
		assertThat(get(boss, "/api/admin/events/{id}", second)).hasStatus(404);
	}

	@Test
	void deletingTheDraftDeletesItsFunctions() {
		long id = draft(ana, body.withOtherDates(days(1)));

		assertThat(delete(ana, "/api/organizer/events/{id}", id)).hasStatus(204);

		assertThat(jdbc.queryForObject("SELECT count(*) FROM event WHERE name = ?", Integer.class, body.name())).isZero();
	}

	@Test
	void reopeningTheSaleOpensItForEveryFunction() {
		long id = approved(ana, boss, body.withOtherDates(days(1)));
		long second = functionsOf(id).get(1);
		jdbc.update("UPDATE event SET sale_opens_at = now() - interval '3 hours', sale_closes_at = now() - interval '1 hour' WHERE name = ?", body.name());
		String window = "{\"saleOpensAt\": \"%s\", \"saleClosesAt\": \"%s\"}".formatted(body.saleOpensAt(), body.saleOpensAt().plus(150, ChronoUnit.MINUTES));

		assertThat(post(ana, "/api/organizer/events/{id}/reopen", window, id)).hasStatusOk();

		assertThat(text(get(ANONYMOUS, "/api/events/{id}", second), "$.saleOpensAt")).isEqualTo(body.saleOpensAt().toString());
	}

	// Case 129
	@Test
	void everyFunctionTakesTheVenue() {
		approved(ana, boss, body.withOtherDates(days(1)));
		long other = draft(ana, validBody(venue).withStartsAt(days(1)));

		MvcTestResult result = post(ana, "/api/organizer/events/{id}/submit", null, other);
		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("VENUE_BUSY");
	}

	@Test
	void anotherEventCannotBeSoldInTheLongerSaleOfTheFunctions() {
		approved(ana, boss, body.withOtherDates(days(1), days(2)).withSale(body.saleOpensAt(), body.saleOpensAt().plus(3, ChronoUnit.HOURS)));
		long other = draft(ana, validBody(newVenue()).withSaleOpensAt(body.saleOpensAt().plus(200, ChronoUnit.MINUTES)));

		MvcTestResult result = post(ana, "/api/organizer/events/{id}/submit", null, other);
		assertThat(result).hasStatus(409);
		assertThat(code(result)).isEqualTo("SALE_OPENING_TOO_CLOSE");
	}

}
