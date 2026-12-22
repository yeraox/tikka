package com.tikka.realtime;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** What other modules may tell a person: the notice reaches every open tab, on any copy of the backend. */
@Component
public class Notifications {

	private static final Logger log = LoggerFactory.getLogger(Notifications.class);

	private final StringRedisTemplate redis;

	private final JsonMapper mapper;

	Notifications(StringRedisTemplate redis, JsonMapper mapper) {
		this.redis = redis;
		this.mapper = mapper;
	}

	/** An order changed to {@code status}. {@code canRetry}: the reservation is back and can be paid again. */
	public void orderChanged(long accountId, String orderId, String status, boolean canRetry) {
		Map<String, Object> notice = new LinkedHashMap<>();
		notice.put("kind", "order");
		notice.put("orderId", orderId);
		notice.put("status", status);
		notice.put("canRetry", canRetry);
		try {
			redis.convertAndSend("user:" + accountId, mapper.writeValueAsString(notice));
		}
		catch (RuntimeException e) {
			log.warn("Could not notify account {} about order {}: {}", accountId, orderId, e.getMessage());
		}
	}

}
