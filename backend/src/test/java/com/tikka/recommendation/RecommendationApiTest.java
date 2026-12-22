package com.tikka.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;
import com.tikka.PaymentApiTest;

/**
 * Shared vocabulary for the recommendation tests. Everything goes through the public HTTP API
 * ({@code GET /api/events/{eventId}/recommendations}, public: no session); SQL only arranges
 * venues, zones, seats and events.
 */
abstract class RecommendationApiTest extends PaymentApiTest {

	/** One seat of a proposal. */
	record ProposedSeat(long id, String row, int number) {
	}

	/** One proposal of the response. */
	record Proposal(long zoneId, String zoneName, int quantity, Object pricePerPlace, Object total, double score,
			List<ProposedSeat> seats) {

		List<Long> seatIds() {
			return seats.stream().map(ProposedSeat::id).toList();
		}

	}

	// ---------------------------------------------------------------- calls

	protected MvcTestResult recommend(long eventId, String query) {
		return mvc.perform(mvc.get().uri("/api/events/{eventId}/recommendations?" + query, eventId));
	}

	/** Recommends with the given extra query (for example {@code "&limit=5"}) and requires 200. */
	protected List<Proposal> proposals(long eventId, int quantity, String extraQuery) {
		MvcTestResult result = recommend(eventId, "quantity=" + quantity + extraQuery);
		assertThat(result).hasStatusOk();
		return parse(result);
	}

	protected List<Proposal> proposals(long eventId, int quantity) {
		return proposals(eventId, quantity, "");
	}

	@SuppressWarnings("unchecked")
	protected static List<Proposal> parse(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		List<Map<String, Object>> raw = JsonPath.read(body(result), "$");
		return raw.stream().map(item -> {
			List<Map<String, Object>> seats = (List<Map<String, Object>>) item.get("seats");
			return new Proposal(((Number) item.get("zoneId")).longValue(), (String) item.get("zoneName"),
					((Number) item.get("quantity")).intValue(), item.get("pricePerPlace"), item.get("total"),
					((Number) item.get("score")).doubleValue(),
					seats.stream().map(seat -> new ProposedSeat(((Number) seat.get("id")).longValue(),
							(String) seat.get("row"), ((Number) seat.get("number")).intValue())).toList());
		}).toList();
	}

	protected static List<List<Long>> seatGroups(List<Proposal> proposals) {
		return proposals.stream().map(proposal -> proposal.seatIds().stream().sorted().toList()).toList();
	}

	protected static List<Long> allSeatIds(List<Proposal> proposals) {
		return proposals.stream().flatMap(proposal -> proposal.seatIds().stream()).collect(Collectors.toList());
	}

	protected static List<String> zoneNames(List<Proposal> proposals) {
		return proposals.stream().map(Proposal::zoneName).toList();
	}

	protected static List<Double> scores(List<Proposal> proposals) {
		return proposals.stream().map(Proposal::score).toList();
	}

	// ---------------------------------------------------------------- scenarios

	/** An approved event, sales open, in a new venue: returns {venueId, eventId}. */
	protected long[] newVenueAndEvent() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long event = fixtures.approvedEvent(venue, "Event " + System.nanoTime(), 30);
		return new long[] { venue, event };
	}

}
