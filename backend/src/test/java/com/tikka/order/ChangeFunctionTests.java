package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Phase 11, cases 133, 134 and 135: the buyer moves a paid order to another function (date) of the same event,
 * choosing seats again. It is all or nothing: a change that is refused leaves the order as it was. Cases 162 and 163:
 * the same when Redis has lost its data and when the event is cancelled meanwhile. The sweep that asks for the refunds
 * of a cancelled event runs often, as in {@code CancelledEventTests}.
 */
@SpringBootTest(properties = { OrderApiTest.SECRET_PROPERTY, OrderApiTest.FAST_GATEWAY,
		OrderApiTest.NO_RECONCILIATION, "tikka.payment.response-timeout=PT5M",
		"tikka.payment.sweep-interval=PT0.5S" })
class ChangeFunctionTests extends OrderApiTest {

	private static final long UNKNOWN_FUNCTION = 999_999_999L;

	/** The simulated gateway keeps working behind the spy: it only counts the refunds. */
	@MockitoSpyBean
	private PaymentGateway gateway;

	@Autowired
	private StringRedisTemplate redisSnapshots;

	/**
	 * Three functions of one event. Stalls: seats 0 to 5 are A1 to A6, seat 6 is accessible (B1) and seat 7 its
	 * companion (B2). There are also a balcony of two seats and a floor of ten places.
	 */
	private SeatedEvent friday;

	private SeatedEvent saturday;

	private SeatedEvent sunday;

	private long[] balconySeats;

	private long floor;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		long venue = fixtures.venue("Venue " + System.nanoTime());
		long stalls = fixtures.zone(venue, "Stalls", "SEATED");
		long[] seats = Arrays.copyOf(fixtures.seats(stalls, "A", 6), 8);
		long[] pair = fixtures.accessibleSeatWithCompanion(stalls, "B", 1);
		seats[6] = pair[0];
		seats[7] = pair[1];
		friday = openSale(venue, stalls, seats);
		long balcony = fixtures.zone(venue, "Balcony", "SEATED");
		balconySeats = fixtures.seats(balcony, "A", 2);
		fixtures.eventZone(friday.eventId(), balcony, "50.00", 2);
		floor = fixtures.zone(venue, "Floor", "GENERAL");
		fixtures.eventZone(friday.eventId(), floor, "30.00", 10);
		saturday = anotherFunction(31);
		sunday = anotherFunction(32);
		ana = newBuyer();
		bob = newBuyer();
	}

	private SeatedEvent anotherFunction(long daysFromNow) {
		long id = fixtures.functionOf(friday.eventId(), Instant.now().plus(daysFromNow, ChronoUnit.DAYS));
		return new SeatedEvent(friday.venueId(), id, friday.zoneId(), friday.seatIds());
	}

	private String buyFloorPlaces(Buyer buyer, SeatedEvent function, int quantity) {
		return payAndSettle(buyer, reserved(buyer, function.eventId(), quantityBody(floor, quantity)));
	}

	// Arranged before anybody looks at the function.
	private void floorCapacity(SeatedEvent function, int capacity) {
		jdbc.update("UPDATE event_zone SET capacity = ? WHERE event_id = ? AND zone_id = ?", capacity,
				function.eventId(), floor);
	}

	private void startsInHours(SeatedEvent function, long hours) {
		jdbc.update("UPDATE event SET starts_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().plus(hours, ChronoUnit.HOURS)), function.eventId());
	}

	// ---------------------------------------------------------------- calls

	private static String seatsChange(long eventId, long... seatIds) {
		String ids = Arrays.stream(seatIds).mapToObj(Long::toString).collect(Collectors.joining(", "));
		return "{\"eventId\": %d, \"seatIds\": [%s]}".formatted(eventId, ids);
	}

	private static String declaredSeatsChange(long eventId, long... seatIds) {
		String ids = Arrays.stream(seatIds).mapToObj(Long::toString).collect(Collectors.joining(", "));
		return "{\"eventId\": %d, \"seatIds\": [%s], \"accessibilityDeclared\": true}".formatted(eventId, ids);
	}

	private static String placesChange(long eventId) {
		return "{\"eventId\": %d}".formatted(eventId);
	}

	private MockMvcRequestBuilder changeRequest(Buyer buyer, String orderId, String body) {
		return as(buyer, mvc.post().uri("/api/orders/{id}/function", orderId))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private MvcTestResult change(Buyer buyer, String orderId, String body) {
		return mvc.perform(changeRequest(buyer, orderId, body));
	}

	private MvcTestResult changeToSeats(Buyer buyer, String orderId, SeatedEvent function, int... positions) {
		return change(buyer, orderId, seatsChange(function.eventId(),
				Arrays.stream(positions).mapToLong(function::seat).toArray()));
	}

	// ---------------------------------------------------------------- checks

	private String seatStatus(SeatedEvent function, int position) {
		return seatStatuses(function.eventId(), function.zoneId()).get(function.seat(position));
	}

	private void assertOrderIsIn(Buyer buyer, String orderId, SeatedEvent function) {
		MvcTestResult current = order(buyer, orderId);
		assertThat(current).hasStatusOk();
		assertThat(text(current, "$.status")).isEqualTo("PAID");
		assertThat((long) number(current, "$.eventId")).isEqualTo(function.eventId());
	}

	/** The order is still in that function with the very same tickets. */
	private void assertUnchanged(Buyer buyer, String orderId, SeatedEvent function, List<String> codes) {
		assertOrderIsIn(buyer, orderId, function);
		assertThat(ticketCodes(buyer)).containsExactlyInAnyOrderElementsOf(codes);
		assertThat(longs(tickets(buyer), "$[*].eventId")).containsOnly(function.eventId());
	}

	private void assertEverySeatIsFree(SeatedEvent function) {
		assertThat(seatStatuses(function.eventId(), function.zoneId()).values()).hasSize(8).containsOnly("FREE");
	}

	// ================================================================ case 133: what a change does

	// Case 133
	@Test
	void theChangeAnswersWithTheSameOrderInTheNewFunction() {
		String orderId = buySeats(ana, friday, 0, 1);

		MvcTestResult changed = changeToSeats(ana, orderId, saturday, 3, 4);

		assertThat(changed).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"id": "%s", "status": "PAID", "eventId": %d, "zoneId": %d, "quantity": 2, "amount": "100.00"}"""
				.formatted(orderId, saturday.eventId(), saturday.zoneId()));
		assertThat(texts(changed, "$.tickets[*].code")).hasSize(2)
				.containsExactlyInAnyOrderElementsOf(ticketCodes(ana));
		assertThat(order(ana, orderId)).hasStatusOk().bodyJson().isLenientlyEqualTo(body(changed));
	}

	// Case 133
	@Test
	void theTicketsAreOfTheNewFunctionWithTheChosenSeatsAndNewCodes() {
		String orderId = buySeats(ana, friday, 0, 1);
		List<String> oldCodes = ticketCodes(ana);

		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();

		MvcTestResult mine = tickets(ana);
		assertThat(longs(mine, "$[*].eventId")).containsExactly(saturday.eventId(), saturday.eventId());
		assertThat(texts(mine, "$[*].row")).containsExactly("A", "A");
		assertThat(longs(mine, "$[*].number")).containsExactlyInAnyOrder(4L, 5L);
		assertThat(ticketCodes(ana)).hasSize(2).doesNotHaveDuplicates().doesNotContainAnyElementsOf(oldCodes);
	}

	// Case 133
	@Test
	void theOldSeatsAreFreedAndTheNewOnesAreSold() {
		String orderId = buySeats(ana, friday, 0, 1);

		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();

		assertEverySeatIsFree(friday);
		assertThat(seatStatuses(saturday.eventId(), saturday.zoneId()))
				.containsEntry(saturday.seat(3), "SOLD").containsEntry(saturday.seat(4), "SOLD")
				.containsEntry(saturday.seat(0), "FREE").containsEntry(saturday.seat(1), "FREE");
	}

	// Case 133
	@Test
	void somebodyElseCanBuyTheOldSeatsAndNobodyTheNewOnes() {
		String orderId = buySeats(ana, friday, 0, 1);
		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();

		assertProblem(reserve(bob, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(3))),
				409, "SEATS_UNAVAILABLE");
		buySeats(bob, friday, 0, 1);

		assertThat(longs(tickets(bob), "$[*].eventId")).containsExactly(friday.eventId(), friday.eventId());
		assertThat(longs(tickets(bob), "$[*].number")).containsExactlyInAnyOrder(1L, 2L);
	}

	// Case 133
	@Test
	void theSameSeatsCanBeKeptInTheNewFunction() {
		String orderId = buySeats(ana, friday, 0, 1);

		assertThat(changeToSeats(ana, orderId, saturday, 0, 1)).hasStatusOk();

		assertThat(longs(tickets(ana), "$[*].number")).containsExactlyInAnyOrder(1L, 2L);
		assertThat(seatStatus(friday, 0)).isEqualTo("FREE");
		assertThat(seatStatus(saturday, 0)).isEqualTo("SOLD");
	}

	// Case 133
	@Test
	void placesOfAGeneralZoneMoveToTheNewFunction() {
		String orderId = buyFloorPlaces(ana, friday, 3);
		List<String> oldCodes = ticketCodes(ana);

		assertThat(change(ana, orderId, placesChange(saturday.eventId()))).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("""
						{"id": "%s", "status": "PAID", "eventId": %d, "zoneId": %d, "quantity": 3, "amount": "90.00"}"""
						.formatted(orderId, saturday.eventId(), floor));

		assertThat(availablePlaces(friday.eventId(), floor)).isEqualTo(10);
		assertThat(availablePlaces(saturday.eventId(), floor)).isEqualTo(7);
		assertThat(longs(tickets(ana), "$[*].eventId")).hasSize(3).containsOnly(saturday.eventId());
		assertThat(ticketCodes(ana)).hasSize(3).doesNotHaveDuplicates().doesNotContainAnyElementsOf(oldCodes);
	}

	// Case 133
	@Test
	void somebodyElseCanBuyTheOldPlaces() {
		floorCapacity(friday, 2);
		String orderId = buyFloorPlaces(ana, friday, 2);
		assertThat(change(ana, orderId, placesChange(saturday.eventId()))).hasStatusOk();

		buyFloorPlaces(bob, friday, 2);

		assertThat(longs(tickets(bob), "$[*].eventId")).containsExactly(friday.eventId(), friday.eventId());
		assertThat(availablePlaces(friday.eventId(), floor)).isZero();
	}

	// Case 133
	@Test
	void nothingIsChargedOrRefundedAndItIsStillTheOnlyPurchase() {
		String orderId = buySeatsWithCard(APPROVED_CARD, ana, friday, 0, 1);

		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();

		assertThat(order(ana, orderId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
				{"status": "PAID", "amount": "100.00", "attempt": 1, "cardLast4": "4242"}""");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isEqualTo(1);
		assertProblem(checkout(ana, friday.eventId()), 409, "ALREADY_PURCHASED_IN_EVENT");
		assertThat(purchaseStatus(ana, friday.eventId())).hasStatusOk().bodyJson()
				.isLenientlyEqualTo("{\"bought\": 2, \"remaining\": 0}");
	}

	// Case 133
	@Test
	void anOrderCanBeChangedAgainEvenBackToTheFirstFunction() {
		String orderId = buySeats(ana, friday, 0, 1);
		List<String> firstCodes = ticketCodes(ana);
		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();
		List<String> secondCodes = ticketCodes(ana);

		assertThat(changeToSeats(ana, orderId, friday, 0, 1)).hasStatusOk();

		assertOrderIsIn(ana, orderId, friday);
		assertThat(ticketCodes(ana)).hasSize(2).doesNotContainAnyElementsOf(firstCodes)
				.doesNotContainAnyElementsOf(secondCodes);
		assertThat(longs(tickets(ana), "$[*].number")).containsExactlyInAnyOrder(1L, 2L);
		assertThat(seatStatus(friday, 0)).isEqualTo("SOLD");
		assertThat(seatStatus(friday, 1)).isEqualTo("SOLD");
		assertEverySeatIsFree(saturday);
	}

	// Case 133
	@Test
	void theFunctionCanBeChangedAfterTheSaleHasClosed() {
		String orderId = buySeats(ana, friday, 0, 1);
		Instant opened = Instant.now().minus(5, ChronoUnit.DAYS);
		for (SeatedEvent function : List.of(friday, saturday, sunday)) {
			fixtures.saleWindow(function.eventId(), opened, opened.plus(2, ChronoUnit.HOURS));
		}

		assertThat(changeToSeats(ana, orderId, saturday, 3, 4)).hasStatusOk();

		assertOrderIsIn(ana, orderId, saturday);
		assertEverySeatIsFree(friday);
		assertThat(seatStatus(saturday, 3)).isEqualTo("SOLD");
	}

	// ---------------------------------------------------------------- accessible seats

	// Case 133
	@Test
	void anAccessibleSeatWithItsCompanionCanBeChosenDeclaringTheNeed() {
		String orderId = buySeats(ana, friday, 0, 1);

		assertThat(change(ana, orderId, declaredSeatsChange(saturday.eventId(), saturday.seat(6), saturday.seat(7))))
				.hasStatusOk();

		assertThat(texts(tickets(ana), "$[*].row")).containsExactly("B", "B");
		assertThat(seatStatus(saturday, 6)).isEqualTo("SOLD");
		assertThat(seatStatus(saturday, 7)).isEqualTo("SOLD");
	}

	// Case 133
	@Test
	void anAccessibleSeatWithoutDeclaringTheNeedIsRejected() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);

		assertProblem(changeToSeats(ana, orderId, saturday, 6), 400, "ACCESSIBILITY_DECLARATION_REQUIRED");

		assertUnchanged(ana, orderId, friday, codes);
		assertEverySeatIsFree(saturday);
	}

	// Case 133
	@Test
	void aCompanionSeatWithoutItsAccessibleSeatIsRejected() {
		String orderId = buySeats(ana, friday, 0, 1);
		List<String> codes = ticketCodes(ana);

		assertProblem(change(ana, orderId, declaredSeatsChange(saturday.eventId(), saturday.seat(7), saturday.seat(5))),
				400, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");

		assertUnchanged(ana, orderId, friday, codes);
		assertEverySeatIsFree(saturday);
	}

	// ================================================================ case 134: who and which order

	// Case 134
	@Test
	void theOrderOfSomebodyElseIsNotFoundAndDoesNotChange() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);

		assertProblem(changeToSeats(bob, orderId, saturday, 3), 404, "ORDER_NOT_FOUND");

		assertUnchanged(ana, orderId, friday, codes);
		assertEverySeatIsFree(saturday);
	}

	// Case 134
	@Test
	void anOrderThatDoesNotExistIsNotFound() {
		assertProblem(changeToSeats(ana, UUID.randomUUID().toString(), saturday, 3), 404, "ORDER_NOT_FOUND");
	}

	// Case 134
	@Test
	void aMalformedOrderIdIsNotFound() {
		assertProblem(changeToSeats(ana, "not-a-uuid", saturday, 3), 404, "ORDER_NOT_FOUND");
	}

	// Case 134
	@Test
	void changingWithoutASessionIsUnauthorized() {
		String orderId = buySeats(ana, friday, 0);

		MvcTestResult anonymous = mvc.perform(withCsrf(mvc.post().uri("/api/orders/{id}/function", orderId))
				.contentType(MediaType.APPLICATION_JSON).content(seatsChange(saturday.eventId(), saturday.seat(3))));

		assertProblem(anonymous, 401, "AUTHENTICATION_REQUIRED");
		assertOrderIsIn(ana, orderId, friday);
	}

	// Case 134
	@Test
	void changingWithoutACsrfTokenIsForbidden() {
		String orderId = buySeats(ana, friday, 0);

		MvcTestResult forged = mvc.perform(mvc.post().uri("/api/orders/{id}/function", orderId).cookie(ana.session())
				.contentType(MediaType.APPLICATION_JSON).content(seatsChange(saturday.eventId(), saturday.seat(3))));

		assertProblem(forged, 403, "ACCESS_DENIED");
		assertOrderIsIn(ana, orderId, friday);
	}

	// Case 134
	@Test
	void anOrderWhosePaymentIsPendingCannotBeChanged() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		assertProblem(changeToSeats(ana, orderId, saturday, 3), 409, "ORDER_NOT_PAID");

		assertThat(orderStatus(ana, orderId)).isEqualTo("PENDING");
		assertEverySeatIsFree(saturday);
	}

	// Case 134
	@Test
	void anOrderWhosePaymentFailedCannotBeChanged() {
		String reservation = reserved(ana, friday.eventId(), seatsBody(friday.zoneId(), friday.seat(0)));
		String orderId = payAccepted(ana, reservation, DECLINED_CARD);
		awaitStatus(ana, orderId, "FAILED");

		assertProblem(changeToSeats(ana, orderId, saturday, 3), 409, "ORDER_NOT_PAID");

		assertEverySeatIsFree(saturday);
	}

	// Case 134
	@Test
	void aRefundedOrderCannotBeChanged() {
		String orderId = buySeats(ana, friday, 0);
		fixtures.refund(orderId);

		assertProblem(changeToSeats(ana, orderId, saturday, 3), 409, "ORDER_NOT_PAID");

		assertEverySeatIsFree(saturday);
	}

	// ---------------------------------------------------------------- when

	// Case 134
	@Test
	void itIsTooLateWhenTheCurrentFunctionStartsInLessThanFortyEightHours() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);
		startsInHours(friday, 47);

		assertProblem(changeToSeats(ana, orderId, saturday, 3), 409, "CHANGE_TOO_LATE");

		assertUnchanged(ana, orderId, friday, codes);
		assertEverySeatIsFree(saturday);
	}

	// Case 134
	@Test
	void itIsTooLateWhenTheNewFunctionStartsInLessThanFortyEightHours() {
		String orderId = buySeats(ana, saturday, 0);
		List<String> codes = ticketCodes(ana);
		startsInHours(friday, 47);

		assertProblem(changeToSeats(ana, orderId, friday, 3), 409, "CHANGE_TOO_LATE");

		assertUnchanged(ana, orderId, saturday, codes);
		assertEverySeatIsFree(friday);
	}

	// Case 134
	@Test
	void withFortyNineHoursLeftTheCurrentFunctionCanStillBeLeft() {
		String orderId = buySeats(ana, friday, 0);
		startsInHours(friday, 49);

		assertThat(changeToSeats(ana, orderId, saturday, 3)).hasStatusOk();

		assertOrderIsIn(ana, orderId, saturday);
	}

	// Case 134
	@Test
	void aFunctionThatStartsInFortyNineHoursCanStillBeChosen() {
		String orderId = buySeats(ana, saturday, 0);
		startsInHours(friday, 49);

		assertThat(changeToSeats(ana, orderId, friday, 3)).hasStatusOk();

		assertOrderIsIn(ana, orderId, friday);
	}

	// ---------------------------------------------------------------- which function

	// Case 134
	@Test
	void aFunctionOfAnotherEventIsInvalid() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);
		SeatedEvent unrelated = anotherEventInTheSameVenue(friday);

		assertProblem(changeToSeats(ana, orderId, unrelated, 3), 400, "INVALID_FUNCTION");

		assertUnchanged(ana, orderId, friday, codes);
		assertEverySeatIsFree(unrelated);
	}

	// Case 134
	@Test
	void theFunctionTheOrderIsAlreadyInIsInvalid() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);

		assertProblem(changeToSeats(ana, orderId, friday, 3), 400, "INVALID_FUNCTION");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(seatStatus(friday, 0)).isEqualTo("SOLD");
		assertThat(seatStatus(friday, 3)).isEqualTo("FREE");
	}

	// Case 134
	@Test
	void aFunctionThatDoesNotExistIsInvalid() {
		String orderId = buySeats(ana, friday, 0);

		assertProblem(change(ana, orderId, seatsChange(UNKNOWN_FUNCTION, friday.seat(3))), 400, "INVALID_FUNCTION");

		assertOrderIsIn(ana, orderId, friday);
	}

	// ---------------------------------------------------------------- which seats

	/** Ana has seats 0 and 1 of the first function and asks for something that is not two seats of the stalls. */
	private void assertInvalidSelectionForTwoSeats(String change) {
		String orderId = buySeats(ana, friday, 0, 1);
		List<String> codes = ticketCodes(ana);

		assertProblem(change(ana, orderId, change), 400, "INVALID_SELECTION");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(seatStatus(friday, 0)).isEqualTo("SOLD");
		assertThat(seatStatus(friday, 1)).isEqualTo("SOLD");
		assertEverySeatIsFree(saturday);
	}

	// Case 134
	@Test
	void fewerSeatsThanTheOrderHasAreRejected() {
		assertInvalidSelectionForTwoSeats(seatsChange(saturday.eventId(), saturday.seat(3)));
	}

	// Case 134
	@Test
	void moreSeatsThanTheOrderHasAreRejected() {
		assertInvalidSelectionForTwoSeats(
				seatsChange(saturday.eventId(), saturday.seat(3), saturday.seat(4), saturday.seat(5)));
	}

	// Case 134
	@Test
	void theSameSeatTwiceIsRejected() {
		assertInvalidSelectionForTwoSeats(seatsChange(saturday.eventId(), saturday.seat(3), saturday.seat(3)));
	}

	// Case 134
	@Test
	void seatsOfAnotherZoneAreRejected() {
		assertInvalidSelectionForTwoSeats(seatsChange(saturday.eventId(), balconySeats));
	}

	// Case 134
	@Test
	void aNumberedZoneNeedsSeats() {
		assertInvalidSelectionForTwoSeats(placesChange(saturday.eventId()));
	}

	// Case 134
	@Test
	void seatsInAGeneralZoneAreRejected() {
		String orderId = buyFloorPlaces(ana, friday, 1);
		List<String> codes = ticketCodes(ana);

		assertProblem(changeToSeats(ana, orderId, saturday, 3), 400, "INVALID_SELECTION");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(availablePlaces(friday.eventId(), floor)).isEqualTo(9);
		assertThat(availablePlaces(saturday.eventId(), floor)).isEqualTo(10);
	}

	// ================================================================ case 135: all or nothing

	private void assertRefusedForTakenSeatAndNothingChanges(String statusOfTheTakenSeat) {
		String orderId = buySeats(ana, friday, 0, 1);
		List<String> codes = ticketCodes(ana);

		assertProblem(changeToSeats(ana, orderId, saturday, 3, 4), 409, "SEATS_UNAVAILABLE");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(seatStatus(friday, 0)).isEqualTo("SOLD");
		assertThat(seatStatus(friday, 1)).isEqualTo("SOLD");
		assertThat(seatStatus(saturday, 3)).isEqualTo("FREE");
		assertThat(seatStatus(saturday, 4)).isEqualTo(statusOfTheTakenSeat);
		assertThat(reserve(newBuyer(), saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(3))))
				.hasStatus(201);
	}

	// Case 135
	@Test
	void whenOneOfTheNewSeatsIsHeldNothingChanges() {
		reserved(bob, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(4)));

		assertRefusedForTakenSeatAndNothingChanges("HELD");
	}

	// Case 135
	@Test
	void whenOneOfTheNewSeatsIsSoldNothingChanges() {
		buySeats(bob, saturday, 4);

		assertRefusedForTakenSeatAndNothingChanges("SOLD");
	}

	private void assertRefusedForLackOfRoomAndNothingChanges() {
		String orderId = buyFloorPlaces(ana, friday, 2);
		List<String> codes = ticketCodes(ana);

		assertProblem(change(ana, orderId, placesChange(saturday.eventId())), 409, "ZONE_FULL");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(availablePlaces(friday.eventId(), floor)).isEqualTo(8);
		assertThat(availablePlaces(saturday.eventId(), floor)).isEqualTo(1);
	}

	// Case 135
	@Test
	void whenPlacesHeldByOthersLeaveNoRoomNothingChanges() {
		floorCapacity(saturday, 3);
		reserved(bob, saturday.eventId(), quantityBody(floor, 2));

		assertRefusedForLackOfRoomAndNothingChanges();
	}

	// Case 135
	@Test
	void whenPlacesSoldToOthersLeaveNoRoomNothingChanges() {
		floorCapacity(saturday, 3);
		buyFloorPlaces(bob, saturday, 2);

		assertRefusedForLackOfRoomAndNothingChanges();
	}

	// ---------------------------------------------------------------- at the same time

	// Case 135
	@RepeatedTest(10)
	void ofTwoOrdersChangingToTheSameSeatExactlyOneSucceeds() {
		String anaOrder = buySeats(ana, friday, 0);
		String bobOrder = buySeats(bob, friday, 1);
		List<String> anaCodes = ticketCodes(ana);
		List<String> bobCodes = ticketCodes(bob);
		String toTheSameSeat = seatsChange(saturday.eventId(), saturday.seat(5));

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, anaOrder, toTheSameSeat), changeRequest(bob, bobOrder, toTheSameSeat)));

		assertThat(count(results, 200)).isEqualTo(1);
		boolean anaWon = results.get(0).getResponse().getStatus() == 200;
		assertProblem(results.get(anaWon ? 1 : 0), 409, "SEATS_UNAVAILABLE");
		assertOrderIsIn(anaWon ? ana : bob, anaWon ? anaOrder : bobOrder, saturday);
		assertThat(longs(tickets(anaWon ? ana : bob), "$[*].number")).containsExactly(6L);
		assertUnchanged(anaWon ? bob : ana, anaWon ? bobOrder : anaOrder, friday, anaWon ? bobCodes : anaCodes);
		assertThat(seatStatus(friday, anaWon ? 0 : 1)).isEqualTo("FREE");
		assertThat(seatStatus(friday, anaWon ? 1 : 0)).isEqualTo("SOLD");
		assertThat(seatStatus(saturday, 5)).isEqualTo("SOLD");
	}

	// Case 135
	@RepeatedTest(10)
	void ofTwoOrdersChangingToTheLastPlaceExactlyOneSucceeds() {
		floorCapacity(saturday, 1);
		String anaOrder = buyFloorPlaces(ana, friday, 1);
		String bobOrder = buyFloorPlaces(bob, friday, 1);
		List<String> anaCodes = ticketCodes(ana);
		List<String> bobCodes = ticketCodes(bob);
		String toTheLastPlace = placesChange(saturday.eventId());

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, anaOrder, toTheLastPlace), changeRequest(bob, bobOrder, toTheLastPlace)));

		assertThat(count(results, 200)).isEqualTo(1);
		boolean anaWon = results.get(0).getResponse().getStatus() == 200;
		assertProblem(results.get(anaWon ? 1 : 0), 409, "ZONE_FULL");
		assertOrderIsIn(anaWon ? ana : bob, anaWon ? anaOrder : bobOrder, saturday);
		assertUnchanged(anaWon ? bob : ana, anaWon ? bobOrder : anaOrder, friday, anaWon ? bobCodes : anaCodes);
		assertThat(availablePlaces(saturday.eventId(), floor)).isZero();
		assertThat(availablePlaces(friday.eventId(), floor)).isEqualTo(9);
	}

	// Case 135
	@RepeatedTest(10)
	void aChangeAndAReservationOfTheSameSeatEndWithExactlyOneOfThemHavingIt() {
		String orderId = buySeats(ana, friday, 0);
		List<String> codes = ticketCodes(ana);

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, orderId, seatsChange(saturday.eventId(), saturday.seat(5))),
				reserveRequest(bob, saturday.eventId(), seatsBody(saturday.zoneId(), saturday.seat(5)))));

		MvcTestResult change = results.get(0);
		MvcTestResult reservation = results.get(1);
		if (change.getResponse().getStatus() == 200) {
			assertProblem(reservation, 409, "SEATS_UNAVAILABLE");
			assertOrderIsIn(ana, orderId, saturday);
			assertThat(seatStatus(friday, 0)).isEqualTo("FREE");
		}
		else {
			assertProblem(change, 409, "SEATS_UNAVAILABLE");
			assertUnchanged(ana, orderId, friday, codes);
			assertThat(seatStatus(friday, 0)).isEqualTo("SOLD");
			// Whoever holds the seat can really buy it.
			payAndSettle(bob, idOfCreated(reservation));
			assertThat(longs(tickets(bob), "$[*].number")).containsExactly(6L);
		}
		assertThat(seatStatus(saturday, 5)).isEqualTo("SOLD");
	}

	// Case 135
	@RepeatedTest(10)
	void twoChangesOfTheSameOrderAtOnceLeaveItsSeatsInExactlyOneFunction() {
		String orderId = buySeats(ana, friday, 0, 1);

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, orderId, seatsChange(saturday.eventId(), saturday.seat(2), saturday.seat(3))),
				changeRequest(ana, orderId, seatsChange(sunday.eventId(), sunday.seat(4), sunday.seat(5)))));

		// One after the other is fine too: the order goes through one function on its way to the other.
		assertThat(count(results, 200)).isBetween(1L, 2L);
		boolean inSaturday = number(order(ana, orderId), "$.eventId") == saturday.eventId();
		SeatedEvent current = inSaturday ? saturday : sunday;
		assertOrderIsIn(ana, orderId, current);
		assertThat(longs(tickets(ana), "$[*].eventId")).containsExactly(current.eventId(), current.eventId());
		assertThat(longs(tickets(ana), "$[*].number"))
				.containsExactlyInAnyOrder(inSaturday ? 3L : 5L, inSaturday ? 4L : 6L);
		assertEverySeatIsFree(friday);
		assertEverySeatIsFree(inSaturday ? sunday : saturday);
		assertThat(seatStatuses(current.eventId(), current.zoneId()).values()).filteredOn("SOLD"::equals).hasSize(2);
		assertThat(seatStatus(current, inSaturday ? 2 : 4)).isEqualTo("SOLD");
		assertThat(seatStatus(current, inSaturday ? 3 : 5)).isEqualTo("SOLD");
	}

	// Case 135
	@RepeatedTest(10)
	void twoChangesOfTheSameGeneralOrderAtOnceLeaveItsPlacesInExactlyOneFunction() {
		String orderId = buyFloorPlaces(ana, friday, 2);

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, orderId, placesChange(saturday.eventId())),
				changeRequest(ana, orderId, placesChange(sunday.eventId()))));

		assertThat(count(results, 200)).isBetween(1L, 2L);
		boolean inSaturday = number(order(ana, orderId), "$.eventId") == saturday.eventId();
		SeatedEvent current = inSaturday ? saturday : sunday;
		assertOrderIsIn(ana, orderId, current);
		assertThat(longs(tickets(ana), "$[*].eventId")).containsExactly(current.eventId(), current.eventId());
		assertThat(availablePlaces(friday.eventId(), floor)).isEqualTo(10);
		assertThat(availablePlaces(current.eventId(), floor)).isEqualTo(8);
		assertThat(availablePlaces(inSaturday ? sunday.eventId() : saturday.eventId(), floor)).isEqualTo(10);
	}

	// ================================================================ case 162: Redis has lost its data

	private record RedisEntry(byte[] value, long millisToLive) {
	}

	/** Everything Redis holds now, whatever its keys are called. */
	private Map<String, RedisEntry> redisSnapshot() {
		Map<String, RedisEntry> snapshot = new HashMap<>();
		for (String key : redisSnapshots.keys("*")) {
			byte[] value = redisSnapshots.dump(key);
			if (value != null) {
				long millis = redisSnapshots.getExpire(key, TimeUnit.MILLISECONDS);
				snapshot.put(key, new RedisEntry(value, Math.max(millis, 0)));
			}
		}
		return snapshot;
	}

	/** Redis comes back as it was then: it has forgotten everything that happened since. */
	private void restoreRedis(Map<String, RedisEntry> snapshot) {
		emptyRedis();
		snapshot.forEach((key, entry) -> redisSnapshots.restore(key, entry.value(), entry.millisToLive(),
				TimeUnit.MILLISECONDS));
	}

	// Case 162
	@Test
	void afterRedisIsEmptiedAnOrderCannotMoveToAFunctionThatIsSoldOut() {
		floorCapacity(saturday, 2);
		buyFloorPlaces(bob, saturday, 2);
		String orderId = buyFloorPlaces(ana, friday, 2);
		List<String> codes = ticketCodes(ana);
		List<String> bobCodes = ticketCodes(bob);
		emptyRedis();
		ana = login(ana);
		bob = login(bob);

		// Any refusal is fine while Redis is being rebuilt.
		assertThat(change(ana, orderId, placesChange(saturday.eventId())).getResponse().getStatus())
				.isBetween(400, 503).isNotEqualTo(500);
		assertUnchanged(ana, orderId, friday, codes);

		// A reservation attempt rebuilds the zone: from here on the answer is the usual one.
		assertProblem(reserve(newBuyer(), saturday.eventId(), quantityBody(floor, 1)), 409, "ZONE_FULL");
		assertProblem(change(ana, orderId, placesChange(saturday.eventId())), 409, "ZONE_FULL");
		assertUnchanged(ana, orderId, friday, codes);
		assertThat(ticketCodes(bob)).containsExactlyInAnyOrderElementsOf(bobCodes);
		assertThat(availablePlaces(saturday.eventId(), floor)).isZero();
	}

	// Case 162
	@Test
	void whenRedisSeesRoomButPostgresDoesNotTheOrderCannotMove() {
		floorCapacity(saturday, 2);
		String orderId = buyFloorPlaces(ana, friday, 2);
		List<String> codes = ticketCodes(ana);
		assertThat(availablePlaces(saturday.eventId(), floor)).isEqualTo(2);
		Map<String, RedisEntry> beforeTheSale = redisSnapshot();
		buyFloorPlaces(bob, saturday, 2);
		List<String> bobCodes = ticketCodes(bob);
		restoreRedis(beforeTheSale);
		// Otherwise this would not test the last word of PostgreSQL.
		assertThat(availablePlaces(saturday.eventId(), floor)).as("places free according to Redis").isEqualTo(2);

		assertProblem(change(ana, orderId, placesChange(saturday.eventId())), 409, "ZONE_FULL");

		assertUnchanged(ana, orderId, friday, codes);
		assertThat(ticketCodes(bob)).containsExactlyInAnyOrderElementsOf(bobCodes);
	}

	// ================================================================ case 163: the event is cancelled meanwhile

	private MockMvcRequestBuilder cancelRequest(Buyer organizer, long eventId) {
		return as(organizer, mvc.post().uri("/api/organizer/events/{id}/cancel", eventId))
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"The singer is ill\"}");
	}

	/** The order of every refund asked of the gateway, repeated if it was asked twice. */
	private List<String> refundedOrders() {
		return Mockito.mockingDetails(gateway).getInvocations().stream()
				.filter(call -> call.getMethod().getName().equals("refund"))
				.map(call -> call.getArgument(0).toString()).toList();
	}

	// Case 163
	@RepeatedTest(10)
	void changingWhileTheEventIsCancelledAlwaysEndsRefundedOnce() {
		Buyer organizer = newAccountWithRole("ORGANIZER");
		for (SeatedEvent function : List.of(friday, saturday, sunday)) {
			fixtures.organizedBy(function.eventId(), fixtures.accountId(organizer.email()));
		}
		String orderId = buySeats(ana, friday, 0, 1);

		List<MvcTestResult> results = performSimultaneously(List.of(
				changeRequest(ana, orderId, seatsChange(saturday.eventId(), saturday.seat(3), saturday.seat(4))),
				cancelRequest(organizer, friday.eventId())));

		assertThat(results.getLast()).hasStatusOk();
		// The change may win or be refused, but it never breaks.
		assertThat(results.getFirst().getResponse().getStatus()).isBetween(200, 499);
		// It ends like this and stays so for longer than the gateway takes to answer.
		Awaitility.await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(20))
				.pollInterval(Duration.ofMillis(100)).untilAsserted(() -> {
					assertThat(orderStatus(ana, orderId)).isEqualTo("REFUNDED");
					assertThat(refundedOrders()).containsExactly(orderId);
					assertThat(ticketCodes(ana)).isEmpty();
					// No function of a cancelled event can be opened, so its seats are only visible here.
					assertThat(jdbc.queryForObject("SELECT count(*) FROM order_seat WHERE active", Integer.class))
							.isZero();
				});
	}

}
