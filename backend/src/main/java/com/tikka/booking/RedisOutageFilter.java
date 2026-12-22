package com.tikka.booking;

import java.io.IOException;

import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.tikka.ProblemJson;
import org.springframework.core.Ordered;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The session lives in Redis, so with Redis down a request fails while its session is read, before it
 * reaches a controller. For the reservation endpoints this turns that failure into a 503; the rest of
 * the API keeps its normal behavior.
 */
@Component
class RedisOutageFilter extends OncePerRequestFilter implements Ordered {

	private static final String[] PATTERNS = { "/api/reservations", "/api/reservations/**",
			"/api/events/*/reservations", "/api/events/*/zones/**", "/api/events/*/recommendations",
			"/api/me/stream" };

	private final AntPathMatcher matcher = new AntPathMatcher();

	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE + 10;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		for (String pattern : PATTERNS) {
			if (matcher.match(pattern, request.getRequestURI())) {
				return false;
			}
		}
		return true;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		try {
			chain.doFilter(request, response);
		}
		catch (ServletException | RuntimeException e) {
			if (!redisIsUnreachable(e) || response.isCommitted()) {
				throw e;
			}
			response.resetBuffer();
			ProblemJson.write(response, HttpStatus.SERVICE_UNAVAILABLE, "RESERVATIONS_UNAVAILABLE");
		}
	}

	private static boolean redisIsUnreachable(Throwable error) {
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

}
