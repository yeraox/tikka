package com.tikka.realtime;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code heartbeat}: time between pings; {@code maxStreams}: open connections this copy accepts. */
@ConfigurationProperties("tikka.realtime")
record RealtimeProperties(Duration heartbeat, Integer maxStreams) {

	RealtimeProperties {
		heartbeat = heartbeat != null ? heartbeat : Duration.ofSeconds(15);
		maxStreams = maxStreams != null ? maxStreams : 2000;
	}

}
