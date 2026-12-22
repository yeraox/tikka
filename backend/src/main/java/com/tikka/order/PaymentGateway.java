package com.tikka.order;

import java.math.BigDecimal;
import java.util.UUID;

/** The payment processor, as the orders need it. The answer to a charge arrives later, as a webhook. */
public interface PaymentGateway {

	/** Asks for the charge. Returns at once; the outcome comes through {@link PaymentOutcomes}. */
	void charge(UUID orderId, BigDecimal amount, String cardNumber);

	/** Gives the money back for an order that was charged too late. */
	void refund(UUID orderId);

}
