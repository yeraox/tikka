package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;
import com.tikka.realtime.HttpCalls.Response;

import com.jayway.jsonpath.JsonPath;

/**
 * Cases 17 and 29: two copies of the backend (two Spring applications in this JVM, on different
 * ports) sharing the same PostgreSQL and Redis. A change made in one copy reaches the clients
 * connected to the other, in both directions.
 *
 * <p>
 * The first copy is the test's own application (on {@code port}); the second is started by
 * {@link SecondCopy}. Both get the same properties.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION })
class TwoCopiesTests extends RealtimeApiTest {

	private static final String[] PROPERTIES = { PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY,
			PaymentApiTest.NO_RECONCILIATION };

	private SecondCopy copyTwo;

	private int portTwo;

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	@BeforeEach
	void arrange() {
		copyTwo = SecondCopy.start(postgresContainer, redisContainer, PROPERTIES);
		portTwo = copyTwo.port();
		show = seatedEvent(6);
		ana = newBuyer();
		bob = newBuyer();
	}

	@AfterEach
	void stopSecondCopy() {
		if (copyTwo != null) {
			copyTwo.close();
		}
	}

	private Response reserveInCopyTwo(Buyer buyer, long eventId, String body) {
		HttpCalls.postAsBuyer(portTwo, "/api/events/" + eventId + "/checkout", buyer.session().getValue(), "{}");
		return HttpCalls.postAsBuyer(portTwo, "/api/events/" + eventId + "/reservations",
				buyer.session().getValue(), body);
	}

	// ---------------------------------------------------------------- the harness itself

	@Test
	void theSecondCopyIsAnotherServerThatSeesTheSameData() {
		assertThat(portTwo).isNotEqualTo(port);

		Response event = HttpCalls.get(portTwo, "/api/events/" + show.eventId());

		assertThat(event.status()).isEqualTo(200);
		assertThat((Number) JsonPath.read(event.body(), "$.id")).isEqualTo((int) show.eventId());
	}

	@Test
	void aSessionOpenedInTheFirstCopyWorksInTheSecond() {
		Response reserved = reserveInCopyTwo(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(5)));

		assertThat(reserved.status()).isEqualTo(201);
	}

	// ---------------------------------------------------------------- case 17

	@Test
	void aReservationMadeInCopyOneReachesTheClientsOfBothCopies() {
		SseClient inOne = mapOf(port, show.eventId());
		SseClient inTwo = mapOf(portTwo, show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));

		expectSeats(inOne, show.zoneId(), "HELD", show.seat(0), show.seat(1));
		expectSeats(inTwo, show.zoneId(), "HELD", show.seat(0), show.seat(1));
		inOne.expectNothing();
		inTwo.expectNothing();
	}

	@Test
	void aReservationMadeInCopyTwoReachesTheClientsOfBothCopies() {
		SseClient inOne = mapOf(port, show.eventId());
		SseClient inTwo = mapOf(portTwo, show.eventId());

		assertThat(reserveInCopyTwo(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(2))).status())
				.isEqualTo(201);

		expectSeats(inOne, show.zoneId(), "HELD", show.seat(2));
		expectSeats(inTwo, show.zoneId(), "HELD", show.seat(2));
		inOne.expectNothing();
		inTwo.expectNothing();
	}

	@Test
	void changesFromBothCopiesArriveInTheOrderTheyHappened() {
		SseClient inOne = mapOf(port, show.eventId());
		SseClient inTwo = mapOf(portTwo, show.eventId());

		reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		expectSeats(inOne, show.zoneId(), "HELD", show.seat(0));
		expectSeats(inTwo, show.zoneId(), "HELD", show.seat(0));
		reserveInCopyTwo(bob, show.eventId(), seatsBody(show.zoneId(), show.seat(1)));
		expectSeats(inOne, show.zoneId(), "HELD", show.seat(1));
		expectSeats(inTwo, show.zoneId(), "HELD", show.seat(1));
		release(ana, text(myReservations(ana), "$[0].id"));

		expectSeats(inOne, show.zoneId(), "FREE", show.seat(0));
		expectSeats(inTwo, show.zoneId(), "FREE", show.seat(0));
	}

	@Test
	void extendingInCopyTwoAnnouncesNothingAndReleasingLaterReachesTheClientOfCopyOne() {
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		SseClient inOne = mapOf(port, show.eventId());

		Response extended = HttpCalls.postAsBuyer(portTwo, "/api/reservations/" + reservation + "/extend",
				ana.session().getValue(), "");
		assertThat(extended.status()).isEqualTo(200);
		inOne.expectNothing(); // extending announces nothing in any copy
		assertThat(release(ana, reservation)).hasStatus(204);

		expectSeats(inOne, show.zoneId(), "FREE", show.seat(0));
	}

	@Test
	void placesChangesMadeInCopyTwoReachTheClientOfCopyOne() {
		GeneralEvent party = generalEvent(10);
		SseClient inOne = mapOf(port, party.eventId());

		assertThat(reserveInCopyTwo(ana, party.eventId(), quantityBody(party.zoneId(), 4)).status()).isEqualTo(201);

		expectPlaces(inOne, party.zoneId(), 4, 0);
	}

	@Test
	void aSaleApprovedInCopyTwoReachesTheClientOfCopyOne() {
		SseClient inOne = mapOf(port, show.eventId());
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		expectSeats(inOne, show.zoneId(), "HELD", show.seat(0));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		Response answered = HttpCalls.postWebhook(portTwo, body, sign(body, WEBHOOK_SECRET));

		assertThat(answered.status()).isEqualTo(200);
		expectSeats(inOne, show.zoneId(), "SOLD", show.seat(0));
	}

	// ---------------------------------------------------------------- case 29

	@Test
	void anOrderPaidInCopyTwoNotifiesTheClientConnectedToCopyOne() {
		SseClient mineInOne = streamOf(port, ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		Response answered = HttpCalls.postWebhook(portTwo, body, sign(body, WEBHOOK_SECRET));

		assertThat(answered.status()).isEqualTo(200);
		expectOrder(mineInOne, orderId, "PAID", false);
		mineInOne.expectNothing();
	}

	@Test
	void anOrderPaidInCopyOneNotifiesTheClientConnectedToCopyTwo() {
		SseClient mineInTwo = streamOf(portTwo, ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		expectOrder(mineInTwo, orderId, "PAID", false);
	}

	@Test
	void aRejectionOfAnOrderPaidInCopyTwoNotifiesTheTabsOfBothCopies() {
		SseClient inOne = streamOf(port, ana);
		SseClient inTwo = streamOf(portTwo, ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		Response paying = HttpCalls.postAsBuyer(portTwo, "/api/reservations/" + reservation + "/orders",
				ana.session().getValue(), cardBody(DECLINED_CARD));
		assertThat(paying.status()).isEqualTo(202);
		String orderId = JsonPath.read(paying.body(), "$.id");

		expectOrder(inOne, orderId, "FAILED", true);
		expectOrder(inTwo, orderId, "FAILED", true);
	}

	@Test
	void anotherAccountDoesNotReceiveMyNoticeInEitherCopy() {
		SseClient bobInOne = streamOf(port, bob);
		SseClient bobInTwo = streamOf(portTwo, bob);
		SseClient anaInOne = streamOf(port, ana);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		String body = webhookBody(newWebhookEventId(), orderId, "APPROVED");

		HttpCalls.postWebhook(portTwo, body, sign(body, WEBHOOK_SECRET));

		expectOrder(anaInOne, orderId, "PAID", false);
		bobInOne.expectNothing();
		bobInTwo.expectNothing();
	}

}
