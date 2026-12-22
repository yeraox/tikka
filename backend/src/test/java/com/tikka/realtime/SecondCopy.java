package com.tikka.realtime;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.tikka.TikkaApplication;

/**
 * A second copy of the backend in the same JVM, on another random port, using the SAME PostgreSQL
 * and Redis containers as the test's own application. Sessions live in Redis, so a session cookie
 * works on both copies.
 */
public final class SecondCopy implements AutoCloseable {

	private final ConfigurableApplicationContext context;

	private SecondCopy(ConfigurableApplicationContext context) {
		this.context = context;
	}

	/** Starts the copy (properties go as command line arguments: they must beat application.properties); {@code properties} are the same ones the test's own application was given. */
	public static SecondCopy start(PostgreSQLContainer postgres, GenericContainer<?> redis, String... properties) {
		List<String> all = new ArrayList<>(List.of(
				"server.port=0",
				"spring.datasource.url=" + postgres.getJdbcUrl(),
				"spring.datasource.username=" + postgres.getUsername(),
				"spring.datasource.password=" + postgres.getPassword(),
				"spring.flyway.url=" + postgres.getJdbcUrl(),
				"spring.flyway.user=" + postgres.getUsername(),
				"spring.flyway.password=" + postgres.getPassword(),
				"spring.data.redis.host=" + redis.getHost(),
				"spring.data.redis.port=" + redis.getMappedPort(6379),
				"spring.main.banner-mode=off"));
		all.addAll(List.of(properties));
		ConfigurableApplicationContext context = new SpringApplicationBuilder(TikkaApplication.class)
				.initializers(applicationContext -> applicationContext.getBeanFactory()
						.registerSingleton("skipTestConfigurations", new SkipTestConfigurations()))
				.run(all.stream().map(property -> "--" + property).toArray(String[]::new));
		return new SecondCopy(context);
	}

	public int port() {
		return Integer.parseInt(context.getEnvironment().getProperty("local.server.port"));
	}

	@Override
	public void close() {
		context.close();
	}

	/** Without a test runner nothing hides {@code @TestConfiguration} classes from the component scan: they would start their own containers. */
	private static final class SkipTestConfigurations extends TypeExcludeFilter {

		@Override
		public boolean match(MetadataReader reader, MetadataReaderFactory factory) {
			return reader.getAnnotationMetadata().isAnnotated(TestConfiguration.class.getName());
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof SkipTestConfigurations;
		}

		@Override
		public int hashCode() {
			return SkipTestConfigurations.class.hashCode();
		}

	}

}
