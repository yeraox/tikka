package com.tikka.booking;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tikka.reservation")
record ReservationProperties(Duration duration, Duration extension, Integer rateLimitPerMinute, Duration sweepInterval) {

	ReservationProperties {
		duration = duration != null ? duration : Duration.ofMinutes(10);
		extension = extension != null ? extension : Duration.ofMinutes(5);
		rateLimitPerMinute = rateLimitPerMinute != null ? rateLimitPerMinute : 10;
		sweepInterval = sweepInterval != null ? sweepInterval : Duration.ofSeconds(1);
	}

}
