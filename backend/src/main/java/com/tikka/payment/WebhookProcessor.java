package com.tikka.payment;

import java.util.UUID;

import com.tikka.ApiException;
import com.tikka.order.PaymentOutcomes;
import com.tikka.order.PaymentOutcomes.Outcome;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks the signature, reads the body and hands the answer to the orders. Used by the endpoint and by the simulated processor alike. */
@Component
class WebhookProcessor {

	private final WebhookSignature signature;

	// resolved when used: the orders need the processor, and the processor answers the orders
	private final ObjectProvider<PaymentOutcomes> outcomes;

	private final JsonMapper json;

	WebhookProcessor(PaymentProperties properties, ObjectProvider<PaymentOutcomes> outcomes, JsonMapper json) {
		this.signature = new WebhookSignature(properties.webhookSecret());
		this.outcomes = outcomes;
		this.json = json;
	}

	String sign(String body) {
		return signature.sign(body);
	}

	void process(String body, String givenSignature) {
		if (!signature.matches(body, givenSignature)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SIGNATURE");
		}
		JsonNode node;
		try {
			node = json.readTree(body);
		}
		catch (RuntimeException e) {
			throw invalid();
		}
		String eventId = text(node, "eventId");
		String orderId = text(node, "orderId");
		String outcome = text(node, "outcome");
		if (eventId == null || eventId.isBlank() || eventId.length() > 100 || orderId == null || outcome == null) {
			throw invalid();
		}
		try {
			outcomes.getObject().apply(eventId, UUID.fromString(orderId), Outcome.valueOf(outcome));
		}
		catch (IllegalArgumentException e) {
			throw invalid();
		}
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value != null && value.isString() ? value.asString() : null;
	}

	private static ApiException invalid() {
		return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
	}

}
