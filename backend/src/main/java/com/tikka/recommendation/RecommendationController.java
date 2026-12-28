package com.tikka.recommendation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.SaleInfo;
import com.tikka.recommendation.Recommender.Preferences;
import com.tikka.recommendation.Recommender.Proposal;
import com.tikka.recommendation.Recommender.SeatRef;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public: the places that fit what the buyer wants. Takes nothing; reserving is a separate step. */
@RestController
class RecommendationController {

	record Recommendation(long zoneId, String zoneName, int quantity, String pricePerPlace, String total,
			BigDecimal score, List<SeatRef> seats) {
	}

	private final CatalogLookup catalog;

	private final Recommender recommender;

	RecommendationController(CatalogLookup catalog, Recommender recommender) {
		this.catalog = catalog;
		this.recommender = recommender;
	}

	// Parameters arrive as text so that every bad one answers with the same VALIDATION_ERROR.
	@GetMapping("/api/events/{eventId}/recommendations")
	List<Recommendation> recommend(@PathVariable long eventId, @RequestParam(required = false) String quantity,
			@RequestParam(required = false) String budget, @RequestParam(required = false) String accessible,
			@RequestParam(required = false) String limit) {
		SaleInfo event = catalog.approvedEvent(eventId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		int wantedQuantity = integer(quantity, 1, event.purchaseLimit());
		BigDecimal wantedBudget = budget == null ? null : positive(budget);
		boolean needsAccessible = accessible != null && bool(accessible);
		int wantedLimit = limit == null ? 3 : integer(limit, 1, 5);
		return recommender.recommend(eventId, new Preferences(wantedQuantity, wantedBudget, needsAccessible, wantedLimit))
				.stream().map(RecommendationController::view).toList();
	}

	private static Recommendation view(Proposal p) {
		return new Recommendation(p.zoneId(), p.zoneName(), p.quantity(), p.pricePerPlace().toPlainString(),
				p.total().toPlainString(), p.score(), p.seats());
	}

	private static int integer(String text, int min, int max) {
		try {
			int value = Integer.parseInt(text == null ? "" : text.trim());
			if (value >= min && value <= max) {
				return value;
			}
		}
		catch (NumberFormatException e) {
			// falls through
		}
		throw invalid();
	}

	/** A plain amount. Exponents are refused: "1e999999999" is short to send and enormous to compute. */
	private static final java.util.regex.Pattern AMOUNT = java.util.regex.Pattern.compile("\\d{1,8}(\\.\\d{1,8})?");

	private static BigDecimal positive(String text) {
		try {
			String amount = text.trim();
			BigDecimal value = AMOUNT.matcher(amount).matches() ? new BigDecimal(amount) : BigDecimal.ZERO;
			if (value.signum() > 0) {
				return value.setScale(Math.max(value.scale(), 2), RoundingMode.UNNECESSARY);
			}
		}
		catch (NumberFormatException e) {
			// falls through
		}
		throw invalid();
	}

	private static boolean bool(String text) {
		if ("true".equals(text)) {
			return true;
		}
		if ("false".equals(text)) {
			return false;
		}
		throw invalid();
	}

	private static ApiException invalid() {
		return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
	}

}
