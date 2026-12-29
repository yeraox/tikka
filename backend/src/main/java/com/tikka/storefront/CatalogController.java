package com.tikka.storefront;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import com.tikka.ApiException;
import com.tikka.booking.EventAvailability;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventZoneInfo;
import com.tikka.catalog.CatalogLookup.UpcomingEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: the catalogue in one request, with what each event card needs. */
@RestController
class CatalogController {

	record VenueView(long id, String name, String type) {
	}

	/** {@code startsAt} is that of the next function; {@code functions}, how many are left. */
	record EventCard(long id, String name, Instant startsAt, Instant lastStartsAt, int functions, Instant saleOpensAt, Instant saleClosesAt, String category, String cover, VenueView venue,
			BigDecimal minPrice, String saleState) {
	}

	private final CatalogLookup catalog;

	private final EventAvailability availability;

	CatalogController(CatalogLookup catalog, EventAvailability availability) {
		this.catalog = catalog;
		this.availability = availability;
	}

	/** Whether occupancy can be read during this request: once Redis fails, the rest is not asked again. */
	private static final class Occupancy {

		boolean reachable = true;

	}

	@GetMapping("/api/events")
	List<EventCard> list() {
		Instant now = Instant.now();
		Occupancy occupancy = new Occupancy();
		return catalog.upcomingEvents().stream().map(event -> card(event, now, occupancy)).toList();
	}

	private EventCard card(UpcomingEvent event, Instant now, Occupancy occupancy) {
		List<EventZoneInfo> zones = catalog.zonesOfEvent(event.id());
		BigDecimal minPrice = zones.stream().map(EventZoneInfo::price).min(Comparator.naturalOrder()).orElse(null);
		return new EventCard(event.id(), event.name(), event.startsAt(), event.lastStartsAt(), event.functionIds().size(), event.saleOpensAt(), event.saleClosesAt(), event.category(), event.cover(),
				new VenueView(event.venueId(), event.venueName(), event.venueType()), minPrice, saleState(event, now, occupancy));
	}

	/**
	 * The catalogue keeps answering without Redis: an open sale whose occupancy cannot be read is shown as on sale,
	 * and the event page or the reservation will tell the truth.
	 */
	private String saleState(UpcomingEvent event, Instant now, Occupancy occupancy) {
		if (now.isBefore(event.saleOpensAt())) {
			return "NOT_YET";
		}
		String withPlacesLeft = now.isBefore(event.saleClosesAt()) ? "ON_SALE" : "CLOSED";
		if (!occupancy.reachable) {
			return withPlacesLeft;
		}
		try {
			boolean anyFree = event.functionIds().stream()
					.anyMatch(function -> availability.of(function).stream().anyMatch(zone -> zone.available() > 0));
			return anyFree ? withPlacesLeft : "SOLD_OUT";
		}
		catch (ApiException unavailable) {
			occupancy.reachable = false;
			return withPlacesLeft;
		}
	}

}
