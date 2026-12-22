package com.tikka.order;

import java.util.UUID;

import org.springframework.stereotype.Component;

/** Where the payment processor's answers arrive. */
@Component
public class PaymentOutcomes {

	public enum Outcome {
		APPROVED, DECLINED
	}

	private final OrderService orders;

	PaymentOutcomes(OrderService orders) {
		this.orders = orders;
	}

	/**
	 * Applies a processor's answer. Repeating the same {@code deliveryId}, or answering an order that is
	 * already settled, changes nothing. 404 if the order does not exist.
	 */
	public void apply(String deliveryId, UUID orderId, Outcome outcome) {
		orders.apply(deliveryId, orderId, outcome);
	}

}
