package com.tikka.realtime;

import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RealtimeProperties.class)
class RealtimeConfiguration {

	/** Every copy of the backend listens to every change and hands it to its own clients. */
	@Bean
	RedisMessageListenerContainer realtimeListeners(RedisConnectionFactory connections, RedisRelay relay) {
		RedisMessageListenerContainer container = new RedisMessageListenerContainer();
		container.setConnectionFactory(connections);
		container.setRecoveryInterval(1000L);
		container.addMessageListener(relay, List.of(new PatternTopic("avail:*"), new PatternTopic("user:*")));
		return container;
	}

}
