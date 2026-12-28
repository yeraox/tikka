package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Cases 30 to 32 (and 45's cousin: a valid request is never a 400): who can ask, what is a valid request. */
class RecommendationValidationTests extends RecommendationApiTest {

	private SeatedEvent show;

	@BeforeEach
	void arrange() {
		show = seatedEvent(6);
		fixtures.purchaseLimit(show.eventId(), 4);
	}

	// ---------------------------------------------------------------- case 30

	@Test
	void anEventThatDoesNotExistIsNotFound() {
		assertProblem(recommend(987654, "quantity=2"), 404, "EVENT_NOT_FOUND");
	}

	// ---------------------------------------------------------------- case 31

	@ParameterizedTest
	@ValueSource(strings = { "", "quantity=", "quantity=0", "quantity=-1", "quantity=5", "quantity=abc",
			"quantity=1.5", "quantity=99999999999999999999" })
	void aMissingOrInvalidQuantityIsAValidationError(String query) {
		assertProblem(recommend(show.eventId(), query), 400, "VALIDATION_ERROR");
	}

	@ParameterizedTest
	@ValueSource(strings = { "budget=0", "budget=0.00", "budget=-1", "budget=-0.01", "budget=abc", "budget=" })
	void aBudgetThatIsNotGreaterThanZeroOrNotANumberIsAValidationError(String budget) {
		assertProblem(recommend(show.eventId(), "quantity=2&" + budget), 400, "VALIDATION_ERROR");
	}

	@ParameterizedTest
	@ValueSource(strings = { "limit=0", "limit=6", "limit=-1", "limit=abc", "limit=" })
	void aLimitOutsideOneToFiveOrNotANumberIsAValidationError(String limit) {
		assertProblem(recommend(show.eventId(), "quantity=2&" + limit), 400, "VALIDATION_ERROR");
	}

	@ParameterizedTest
	@ValueSource(strings = { "accessible=maybe", "accessible=2", "accessible=" })
	void anAccessibleThatIsNotABooleanIsAValidationError(String accessible) {
		assertProblem(recommend(show.eventId(), "quantity=2&" + accessible), 400, "VALIDATION_ERROR");
	}

	@Test
	void theQuantityLimitIsTheEventsPurchaseLimit() {
		fixtures.purchaseLimit(show.eventId(), 2);

		assertProblem(recommend(show.eventId(), "quantity=3"), 400, "VALIDATION_ERROR");
		assertThat(recommend(show.eventId(), "quantity=2")).hasStatusOk();
	}

	@Test
	void aLargerPurchaseLimitAllowsLargerQuantities() {
		fixtures.purchaseLimit(show.eventId(), 6);

		MvcTestResult result = recommend(show.eventId(), "quantity=6");

		assertThat(result).hasStatusOk();
		assertThat(allSeatIds(parse(result))).hasSize(6);
	}

	@Test
	void theValidBoundariesAreAccepted() {
		assertThat(recommend(show.eventId(), "quantity=1")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=4")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=2&limit=1")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=2&limit=5")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=2&budget=0.01")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=2&accessible=true")).hasStatusOk();
		assertThat(recommend(show.eventId(), "quantity=2&accessible=false")).hasStatusOk();
	}

	@Test
	void aValidationErrorIsAProblemDetailWithItsStatus() {
		MvcTestResult result = recommend(show.eventId(), "quantity=0");

		assertThat(result).hasStatus(400).bodyJson()
				.isLenientlyEqualTo("{\"status\": 400, \"code\": \"VALIDATION_ERROR\"}");
	}

	/** Phase 11: a short text can write a number with two billion digits; it must be refused, not computed. */
	@Test
	void aBudgetInExponentNotationIsRefused() {
		assertProblem(recommend(show.eventId(), "quantity=2&budget=1e2147483647"), 400, "VALIDATION_ERROR");
		assertProblem(recommend(show.eventId(), "quantity=2&budget=1e3"), 400, "VALIDATION_ERROR");
	}

	// ---------------------------------------------------------------- case 32

	@Test
	void itWorksWithoutASession() {
		MvcTestResult result = recommend(show.eventId(), "quantity=2");

		assertThat(result).hasStatusOk();
		assertThat(parse(result)).isNotEmpty();
	}

	@Test
	void itAlsoWorksWithASession() {
		Buyer ana = newBuyer();

		MvcTestResult result = mvc.perform(as(ana, mvc.get().uri("/api/events/{id}/recommendations?quantity=2",
				show.eventId())));

		assertThat(result).hasStatusOk();
		assertThat(parse(result)).isNotEmpty();
	}

	@Test
	void itDoesNotCheckWhetherTheSaleIsOpen() {
		SeatedEvent notYet = seatedEventWithSaleOpeningAt(4, Instant.now().plus(2, ChronoUnit.DAYS));

		MvcTestResult result = recommend(notYet.eventId(), "quantity=2");

		assertThat(result).hasStatusOk();
		assertThat(parse(result)).isNotEmpty();
	}

}
