package com.tikka.realtime;

import com.tikka.ApiException;
import com.tikka.account.AccountPrincipal;
import com.tikka.catalog.CatalogLookup;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class StreamController {

	private final Streams streams;

	private final CatalogLookup catalog;

	StreamController(Streams streams, CatalogLookup catalog) {
		this.streams = streams;
		this.catalog = catalog;
	}

	/** Public: changes in the availability of an event. */
	@GetMapping(path = "/api/events/{eventId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter map(@PathVariable long eventId, HttpServletRequest request) {
		catalog.approvedEvent(eventId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		return streams.openForEvent(eventId, request.getRemoteAddr());
	}

	/** Notices for my account. */
	@GetMapping(path = "/api/me/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter mine(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request) {
		return streams.openForAccount(account.id(), request.getRemoteAddr());
	}

}
