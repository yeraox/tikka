package com.tikka.realtime;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain HTTP calls to a real server port, for the tests that talk to a second copy of the backend.
 * Sends the CSRF token the way the frontend does: the XSRF-TOKEN cookie echoed in a header.
 */
public final class HttpCalls {

	public record Response(int status, String body) {
	}

	private static final Pattern XSRF = Pattern.compile("XSRF-TOKEN=([^;]+)");

	private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();

	private HttpCalls() {
	}

	/** POST as a signed-in buyer ({@code session} is the SESSION cookie value) with a CSRF token. */
	public static Response postAsBuyer(int port, String path, String session, String json) {
		String xsrf = xsrfToken(port);
		return send(request(port, path).header("Content-Type", "application/json")
				.header("Cookie", "SESSION=" + session + "; XSRF-TOKEN=" + xsrf).header("X-XSRF-TOKEN", xsrf)
				.POST(HttpRequest.BodyPublishers.ofString(json)));
	}

	/** POST without session or CSRF token, with the given signature header (the payment webhook). */
	public static Response postWebhook(int port, String json, String signature) {
		return send(request(port, "/api/webhooks/payments").header("Content-Type", "application/json")
				.header("X-Signature", signature).POST(HttpRequest.BodyPublishers.ofString(json)));
	}

	public static Response get(int port, String path) {
		return send(request(port, path).GET());
	}

	private static String xsrfToken(int port) {
		try {
			HttpResponse<String> response = HTTP.send(request(port, "/api/events").GET().build(),
					HttpResponse.BodyHandlers.ofString());
			for (String cookie : response.headers().allValues("Set-Cookie")) {
				Matcher matcher = XSRF.matcher(cookie);
				if (matcher.find()) {
					return matcher.group(1);
				}
			}
			throw new AssertionError("no XSRF-TOKEN cookie on port " + port);
		}
		catch (Exception e) {
			throw new AssertionError("could not get a CSRF token from port " + port, e);
		}
	}

	private static HttpRequest.Builder request(int port, String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(15));
	}

	private static Response send(HttpRequest.Builder request) {
		try {
			HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
			return new Response(response.statusCode(), response.body());
		}
		catch (Exception e) {
			throw new AssertionError("HTTP call failed: " + e, e);
		}
	}

}
