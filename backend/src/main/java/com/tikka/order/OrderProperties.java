package com.tikka.order;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tikka.payment")
record OrderProperties(Duration responseTimeout, Duration minRetryTime, Duration sweepInterval,
		String cardFingerprintKey) {

	OrderProperties {
		responseTimeout = responseTimeout != null ? responseTimeout : Duration.ofMinutes(2);
		minRetryTime = minRetryTime != null ? minRetryTime : Duration.ofMinutes(2);
		sweepInterval = sweepInterval != null ? sweepInterval : Duration.ofSeconds(1);
		cardFingerprintKey = cardFingerprintKey != null ? cardFingerprintKey : "dev-card-fingerprint-key";
	}

}
