package com.tikka.realtime;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code heartbeat}: time between pings; {@code maxStreams}: open connections this copy accepts;
 * {@code maxStreamsPerAddress}: how many of them from one address, so that nobody takes them all.
 */
@ConfigurationProperties("tikka.realtime")
record RealtimeProperties(Duration heartbeat, Integer maxStreams, Integer maxStreamsPerAddress) {

	RealtimeProperties {
		heartbeat = heartbeat != null ? heartbeat : Duration.ofSeconds(15);
		maxStreams = maxStreams != null ? maxStreams : 2000;
		maxStreamsPerAddress = maxStreamsPerAddress != null ? maxStreamsPerAddress : 100;
	}

}
