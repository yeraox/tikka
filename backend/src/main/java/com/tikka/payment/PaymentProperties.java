package com.tikka.payment;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tikka.payment")
record PaymentProperties(String webhookSecret, Duration gatewayDelay) {

	PaymentProperties {
		webhookSecret = webhookSecret != null ? webhookSecret : "dev-webhook-secret";
		gatewayDelay = gatewayDelay != null ? gatewayDelay : Duration.ofSeconds(2);
	}

}
