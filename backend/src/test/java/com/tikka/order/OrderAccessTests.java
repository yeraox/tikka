package com.tikka.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Who may read an order. */
class OrderAccessTests extends OrderApiTest {

	private SeatedEvent show;

	private Buyer ana;

	private Buyer bob;

	private String orderId;

	@BeforeEach
	void arrange() {
		show = seatedEvent(3);
		ana = newBuyer();
		bob = newBuyer();
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0)));
		orderId = payAccepted(ana, reservation, SILENT_CARD);
	}

	@Test
	void consultingAnOrderWithoutASessionIsUnauthorized() {
		assertProblem(mvc.perform(mvc.get().uri("/api/orders/{id}", orderId)), 401, "AUTHENTICATION_REQUIRED");
	}

	@Test
	void consultingAnotherPersonsOrderIsNotFound() {
		assertProblem(order(bob, orderId), 404, "ORDER_NOT_FOUND");
	}

	@Test
	void consultingAnotherPersonsOrderRevealsNothingAboutIt() {
		assertThat(body(order(bob, orderId))).doesNotContain(orderId).doesNotContain("9999");
	}

	@Test
	void consultingAnOrderThatDoesNotExistIsNotFound() {
		assertProblem(order(ana, UUID.randomUUID().toString()), 404, "ORDER_NOT_FOUND");
	}

	@Test
	void theOwnerStillSeesTheOrderAfterSomeoneElseTriedToRead() {
		order(bob, orderId);

		assertThat(order(ana, orderId)).hasStatusOk();
	}

}
