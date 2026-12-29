package com.tikka.catalog;

import com.tikka.ApiException;
import com.tikka.catalog.EventPages.EventPage;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
class EventController {

	private final EventPages pages;

	EventController(EventPages pages) {
		this.pages = pages;
	}

	@GetMapping("/{id}")
	EventPage detail(@PathVariable Long id) {
		return pages.published(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

}
