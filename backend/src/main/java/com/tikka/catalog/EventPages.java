package com.tikka.catalog;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

/** An event as buyers see it. The administrator's preview is the same page, so that they never differ. */
@Component
public class EventPages {

	private final EventRepository events;

	private final EventZoneRepository eventZones;

	private final CatalogLookup catalog;

	EventPages(EventRepository events, EventZoneRepository eventZones, CatalogLookup catalog) {
		this.events = events;
		this.eventZones = eventZones;
		this.catalog = catalog;
	}

	public record VenueView(Long id, String name, String type) {
	}

	public record ZoneView(Long id, String name, String type, BigDecimal price) {
	}

	/** One of the dates of the event: each has its own seats. */
	public record FunctionView(long id, Instant startsAt) {
	}

	public record EventPage(Long id, String name, Instant startsAt, int durationMinutes, List<FunctionView> functions,
			Instant saleOpensAt, Instant saleClosesAt, String category, String cover, int purchaseLimit, VenueView venue,
			List<ZoneView> zones) {
	}

	Optional<EventPage> published(long eventId) {
		return events.findWithVenueById(eventId).filter(e -> "APPROVED".equals(e.getStatus())).map(this::page);
	}

	/** Whatever its status. */
	public Optional<EventPage> preview(long eventId) {
		return events.findWithVenueById(eventId).map(this::page);
	}

	private EventPage page(Event event) {
		List<ZoneView> zones = eventZones.findByEventId(event.getId()).stream()
				.map(ez -> new ZoneView(ez.getZone().getId(), ez.getZone().getName(), ez.getZone().getType(), ez.getPrice()))
				.toList();
		Venue venue = event.getVenue();
		return new EventPage(event.getId(), event.getName(), event.getStartsAt(), event.getDurationMinutes(),
				catalog.functionsOf(event.getId()).stream().map(f -> new FunctionView(f.id(), f.startsAt())).toList(),
				event.getSaleOpensAt(), event.getSaleClosesAt(), event.getCategory(), event.getCover(), event.getPurchaseLimit(),
				new VenueView(venue.getId(), venue.getName(), venue.getType()), zones);
	}

}
