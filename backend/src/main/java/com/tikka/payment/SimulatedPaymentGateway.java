package com.tikka.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.tikka.order.PaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * A fake processor for a portfolio with no budget. By the card number it approves, declines or never
 * answers, and it answers the way a real one would: a signed webhook, later.
 */
@Component
class SimulatedPaymentGateway implements PaymentGateway {

	private static final Logger log = LoggerFactory.getLogger(SimulatedPaymentGateway.class);

	static final String DECLINED_CARD = "4000000000000002";

	static final String SILENT_CARD = "4000000000009999";

	private final PaymentProperties properties;

	private final WebhookProcessor processor;

	private final TaskScheduler scheduler;

	SimulatedPaymentGateway(PaymentProperties properties, WebhookProcessor processor, TaskScheduler scheduler) {
		this.properties = properties;
		this.processor = processor;
		this.scheduler = scheduler;
	}

	@Override
	public void charge(UUID orderId, BigDecimal amount, String cardNumber) {
		if (SILENT_CARD.equals(cardNumber)) {
			return;
		}
		String outcome = DECLINED_CARD.equals(cardNumber) ? "DECLINED" : "APPROVED";
		String body = "{\"eventId\":\"evt_%s\",\"orderId\":\"%s\",\"outcome\":\"%s\"}".formatted(UUID.randomUUID(),
				orderId, outcome);
		scheduler.schedule(() -> {
			try {
				processor.process(body, processor.sign(body));
			}
			catch (RuntimeException e) {
				log.warn("The simulated processor could not deliver its answer for order {}: {}", orderId, e.getMessage());
			}
		}, Instant.now().plus(properties.gatewayDelay()));
	}

	@Override
	public void refund(UUID orderId) {
		log.info("Simulated refund of order {}", orderId);
	}

}
