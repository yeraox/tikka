package com.tikka;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** An API error: an HTTP status plus a stable code the frontend translates. */
public class ApiException extends ErrorResponseException {

	private final HttpHeaders headers = new HttpHeaders();

	public ApiException(HttpStatus status, String code) {
		super(status, problem(status, code), null);
	}

	public ApiException(HttpStatus status, String code, String property, Object value) {
		super(status, problem(status, code, property, value), null);
	}

	/** Adds a response header, such as {@code Retry-After}. */
	public ApiException withHeader(String name, String value) {
		headers.add(name, value);
		return this;
	}

	@Override
	public HttpHeaders getHeaders() {
		return headers;
	}

	private static ProblemDetail problem(HttpStatus status, String code) {
		ProblemDetail problem = ProblemDetail.forStatus(status);
		problem.setProperty("code", code);
		return problem;
	}

	private static ProblemDetail problem(HttpStatus status, String code, String property, Object value) {
		ProblemDetail problem = problem(status, code);
		problem.setProperty(property, value);
		return problem;
	}

}
