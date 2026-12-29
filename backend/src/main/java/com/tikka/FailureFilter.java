package com.tikka;

import java.io.IOException;
import java.util.Arrays;

import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The outermost filter: whatever nobody handled leaves the API as a problem with a {@code code}. The session lives
 * in Redis, so with Redis down a request fails while its session is read, before it reaches a controller: that is a
 * 503. The catalog is the same for everyone and does not need the session: it is read without it, and stays up.
 */
@Component
class FailureFilter extends OncePerRequestFilter implements Ordered {

	private static final Logger log = LoggerFactory.getLogger(FailureFilter.class);

	private static final String CATALOG = "/api/events(/\\d+)?";

	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE + 10;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean catalog = "GET".equals(request.getMethod()) && request.getRequestURI().matches(CATALOG);
		try {
			chain.doFilter(catalog ? new WithoutSession(request) : request, response);
		}
		catch (ServletException | RuntimeException e) {
			boolean signedOut = sessionEndedHalfWay(e);
			if (response.isCommitted()) {
				if (signedOut) {
					return; // a live connection that ends after signing out: nobody is left to tell
				}
				throw e;
			}
			response.resetBuffer();
			if (signedOut) {
				ProblemJson.write(response, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED");
				return;
			}
			if (storeIsUnreachable(e)) {
				ProblemJson.write(response, HttpStatus.SERVICE_UNAVAILABLE, "RESERVATIONS_UNAVAILABLE");
				return;
			}
			log.error("{} {} failed", request.getMethod(), request.getRequestURI(), e);
			ProblemJson.write(response, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
		}
	}

	/** Live connections end in another dispatch of the same request. */
	@Override
	protected boolean shouldNotFilterAsyncDispatch() {
		return false;
	}

	/** Spring Session refuses to save a session that another request has just closed, and has no type of its own for it. */
	private static boolean sessionEndedHalfWay(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof IllegalStateException && "Session was invalidated".equals(cause.getMessage())) {
				return true;
			}
		}
		return false;
	}

	private static boolean storeIsUnreachable(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof DataAccessResourceFailureException || cause instanceof QueryTimeoutException
					|| (cause instanceof RedisException && !(cause instanceof RedisCommandExecutionException))) {
				return true;
			}
			if (cause.getCause() == cause) {
				break;
			}
		}
		return false;
	}

	private static final class WithoutSession extends HttpServletRequestWrapper {

		WithoutSession(HttpServletRequest request) {
			super(request);
		}

		@Override
		public Cookie[] getCookies() {
			Cookie[] cookies = super.getCookies();
			return cookies == null ? null
					: Arrays.stream(cookies).filter(cookie -> !"SESSION".equals(cookie.getName())).toArray(Cookie[]::new);
		}

	}

}
