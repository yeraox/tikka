package com.tikka;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/** Writes the API error format by hand, for the places where Spring's exception handling does not reach (filters). */
public final class ProblemJson {

	private ProblemJson() {
	}

	public static void write(HttpServletResponse response, HttpStatus status, String code) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		byte[] body = "{\"type\":\"about:blank\",\"title\":\"%s\",\"status\":%d,\"code\":\"%s\"}"
				.formatted(status.getReasonPhrase(), status.value(), code).getBytes(StandardCharsets.UTF_8);
		response.setContentLength(body.length);
		// The stream and not the writer: a controller that failed half-way has already asked for the stream, and only one is allowed.
		response.getOutputStream().write(body);
	}

}
