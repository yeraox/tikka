package com.tikka;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;

/**
 * Base for tests through the HTTP API with real PostgreSQL and Redis.
 * Test data is arranged with SQL because the API to create it does not exist yet.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

	@Autowired
	protected MockMvcTester mvc;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	private StringRedisTemplate redis;

	protected TestFixtures fixtures;

	/** Sends the CSRF token the way the frontend does: from the XSRF-TOKEN cookie, echoed in a header. */
	protected MockMvcRequestBuilder withCsrf(MockMvcRequestBuilder request) {
		Cookie xsrf = mvc.perform(mvc.get().uri("/api/events")).getResponse().getCookie("XSRF-TOKEN");
		return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
	}

	@BeforeEach
	void cleanDatabase() {
		truncateEverything(3);
		redis.execute((RedisCallback<Object>) connection -> {
			connection.serverCommands().flushAll();
			return null;
		});
		fixtures = new TestFixtures(jdbc);
	}

	/** The simulated gateway of the previous test may still be answering: if both lock each other, clean again. */
	private void truncateEverything(int attempts) {
		try {
			jdbc.execute("""
					DO $$ DECLARE t text; BEGIN
					  FOR t IN SELECT tablename FROM pg_tables
					           WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'
					  LOOP EXECUTE 'TRUNCATE TABLE ' || quote_ident(t) || ' CASCADE'; END LOOP;
					END $$""");
		}
		catch (PessimisticLockingFailureException deadlock) {
			if (attempts == 1) {
				throw deadlock;
			}
			truncateEverything(attempts - 1);
		}
	}

}
