package com.tikka;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** An API error: an HTTP status plus a stable code the frontend translates. */
public class ApiException extends ErrorResponseException {

	public ApiException(HttpStatus status, String code) {
		super(status, problem(status, code), null);
	}

	private static ProblemDetail problem(HttpStatus status, String code) {
		ProblemDetail problem = ProblemDetail.forStatus(status);
		problem.setProperty("code", code);
		return problem;
	}

}
