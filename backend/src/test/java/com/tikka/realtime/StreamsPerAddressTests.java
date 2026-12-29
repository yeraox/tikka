package com.tikka.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.tikka.PaymentApiTest;

/** Phase 11, case 85: one address cannot take every live connection. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		PaymentApiTest.SECRET_PROPERTY, PaymentApiTest.FAST_GATEWAY, PaymentApiTest.NO_RECONCILIATION,
		"tikka.realtime.max-streams-per-address=2" })
class StreamsPerAddressTests extends RealtimeApiTest {

	private final List<SseClient> opened = new ArrayList<>();

	private String path;

	@BeforeEach
	void arrange() {
		path = "/api/events/" + seatedEvent(3).eventId() + "/stream";
	}

	@AfterEach
	void close() {
		opened.forEach(SseClient::close);
	}

	private SseClient from(String address) {
		SseClient client = SseClient.open(port, path, null, address);
		opened.add(client);
		return client;
	}

	@Test
	void anAddressAtItsLimitIsRejectedAndAnotherOneCanStillConnect() {
		assertThat(from("203.0.113.7").status()).isEqualTo(200);
		assertThat(from("203.0.113.7").status()).isEqualTo(200);

		SseClient third = from("203.0.113.7");

		assertThat(third.status()).isEqualTo(429);
		assertThat(problemCode(third.errorBody())).isEqualTo("TOO_MANY_STREAMS");
		assertThat(from("203.0.113.8").status()).isEqualTo(200);
	}

}
