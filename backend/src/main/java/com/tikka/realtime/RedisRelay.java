package com.tikka.realtime;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Turns a Redis message ({@code {"kind": ..., ...}}) into the SSE event of that kind for its clients. */
@Component
class RedisRelay implements MessageListener {

	private static final Logger log = LoggerFactory.getLogger(RedisRelay.class);

	private final Streams streams;

	private final JsonMapper mapper;

	RedisRelay(Streams streams, JsonMapper mapper) {
		this.streams = streams;
		this.mapper = mapper;
	}

	@Override
	public void onMessage(Message message, byte[] pattern) {
		try {
			String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
			JsonNode parsed = mapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
			ObjectNode data = (ObjectNode) parsed;
			String kind = data.remove("kind").asString();
			if (channel.startsWith("avail:")) {
				streams.toEvent(Long.parseLong(channel.substring("avail:".length())), kind, data.toString());
			}
			else if (channel.startsWith("user:")) {
				streams.toAccount(Long.parseLong(channel.substring("user:".length())), kind, data.toString());
			}
		}
		catch (RuntimeException e) {
			log.warn("Ignoring a malformed real-time message: {}", e.getMessage());
		}
	}

}
