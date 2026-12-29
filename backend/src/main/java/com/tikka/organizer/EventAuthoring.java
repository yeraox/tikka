package com.tikka.organizer;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.tikka.ApiException;
import com.tikka.catalog.SaleCalendar;
import com.tikka.order.EventSales;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.VenueZone;
import com.tikka.catalog.CatalogLookup.ZoneDetail;
import com.tikka.organizer.OrganizerController.EventRequest;
import com.tikka.organizer.OrganizerController.ZoneRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Creating, editing and sending to review the events of one organizer. */
@Service
class EventAuthoring {

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final CatalogLookup catalog;

	private final SaleCalendar calendar;

	private final EventSales sales;

	EventAuthoring(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog, SaleCalendar calendar,
			EventSales sales) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
		this.calendar = calendar;
		this.sales = sales;
	}

	EventDetail create(long organizerId, EventRequest request) {
		validate(request);
		long id = tx.execute(status -> {
			long created = jdbc.sql("""
					INSERT INTO event (venue_id, organizer_id, name, starts_at, sale_opens_at, sale_closes_at, status, purchase_limit, category)
					VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?) RETURNING id""")
					.params(request.venueId(), organizerId, request.name().trim(), Timestamp.from(request.startsAt()),
							Timestamp.from(request.saleOpensAt()), Timestamp.from(request.saleClosesAt()), request.purchaseLimit(), request.categoryOrDefault())
					.query(Long.class).single();
			insertZones(created, request.zones());
			return created;
		});
		return mine(organizerId, id);
	}

	/** The event if it is this organizer's; anything else looks like an event that does not exist. */
	EventDetail mine(long organizerId, long eventId) {
		return catalog.eventDetail(eventId).filter(e -> e.organizerId() == organizerId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

	List<EventDetail> mine(long organizerId) {
		return catalog.eventIdsOfOrganizer(organizerId).stream().map(id -> mine(organizerId, id)).toList();
	}

	EventDetail update(long organizerId, long eventId, EventRequest request) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			lock(organizerId, eventId);
			EventDetail current = mine(organizerId, eventId);
			if ("IN_REVIEW".equals(current.status())) {
				throw new ApiException(HttpStatus.CONFLICT, "EVENT_NOT_EDITABLE");
			}
			// The lock on the event also stops new orders until this ends: none can slip in after looking.
			if (sales.of(eventId).committed() > 0) {
				throw new ApiException(HttpStatus.CONFLICT, "EVENT_HAS_SALES");
			}
			validate(request);
			if ("APPROVED".equals(current.status())) {
				updateApproved(current, request);
			}
			else {
				jdbc.sql("""
						UPDATE event SET venue_id = ?, name = ?, starts_at = ?, sale_opens_at = ?, sale_closes_at = ?, purchase_limit = ?, category = ?
						WHERE id = ?""")
						.params(request.venueId(), request.name().trim(), Timestamp.from(request.startsAt()),
								Timestamp.from(request.saleOpensAt()), Timestamp.from(request.saleClosesAt()), request.purchaseLimit(),
								request.categoryOrDefault(), eventId)
						.update();
				jdbc.sql("DELETE FROM event_zone WHERE event_id = ?").param(eventId).update();
				insertZones(eventId, request.zones());
			}
		});
		return mine(organizerId, eventId);
	}

	/** After approval the opening, the venue and the set of zones are fixed; with the sale open so are its closing, prices, capacities, the limit and the category. */
	private void updateApproved(EventDetail current, EventRequest request) {
		Set<Long> currentZones = current.zones().stream().map(ZoneDetail::zoneId).collect(Collectors.toSet());
		Set<Long> requestedZones = request.zones().stream().map(ZoneRequest::zoneId).collect(Collectors.toSet());
		if (request.venueId() != current.venueId() || !request.saleOpensAt().equals(current.saleOpensAt())
				|| !currentZones.equals(requestedZones)) {
			throw new ApiException(HttpStatus.CONFLICT, "EVENT_NOT_EDITABLE");
		}
		boolean salesOpen = !Instant.now().isBefore(current.saleOpensAt());
		boolean changesCategory = !request.categoryOrDefault().equals(current.category());
		boolean changesClosing = !request.saleClosesAt().equals(current.saleClosesAt());
		if (salesOpen && (changesMoney(current, request) || changesCategory || changesClosing)) {
			throw new ApiException(HttpStatus.CONFLICT, "SALE_OPEN_LOCKED");
		}
		if (request.saleClosesAt().isAfter(current.saleClosesAt())) {
			calendar.requireApart(current.id(), request.saleOpensAt(), request.saleClosesAt());
		}
		jdbc.sql("UPDATE event SET name = ?, starts_at = ?, sale_closes_at = ?, purchase_limit = ?, category = ? WHERE id = ?")
				.params(request.name().trim(), Timestamp.from(request.startsAt()), Timestamp.from(request.saleClosesAt()),
						request.purchaseLimit(), request.categoryOrDefault(), current.id())
				.update();
		for (ZoneRequest zone : request.zones()) {
			jdbc.sql("UPDATE event_zone SET price = ?, capacity = ? WHERE event_id = ? AND zone_id = ?")
					.params(zone.price(), zone.capacity(), current.id(), zone.zoneId()).update();
		}
	}

	private static boolean changesMoney(EventDetail current, EventRequest request) {
		if (request.purchaseLimit() != current.purchaseLimit()) {
			return true;
		}
		Map<Long, ZoneDetail> byId = new HashMap<>();
		current.zones().forEach(z -> byId.put(z.zoneId(), z));
		for (ZoneRequest zone : request.zones()) {
			ZoneDetail old = byId.get(zone.zoneId());
			if (old.price().compareTo(zone.price()) != 0 || !java.util.Objects.equals(old.capacity(), zone.capacity())) {
				return true;
			}
		}
		return false;
	}

	EventDetail submit(long organizerId, long eventId) {
		tx.executeWithoutResult(status -> {
			lock(organizerId, eventId);
			EventDetail current = mine(organizerId, eventId);
			if (!"DRAFT".equals(current.status()) && !"REJECTED".equals(current.status())) {
				throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
			}
			calendar.requireFuture(current.saleOpensAt());
			jdbc.sql("UPDATE event SET status = 'IN_REVIEW', rejection_reason = NULL WHERE id = ?").param(eventId).update();
		});
		return mine(organizerId, eventId);
	}

	/** A new sale window for what is left. It needs no review: nothing of what was approved changes but the hours. */
	EventDetail reopen(long organizerId, long eventId, Instant opensAt, Instant closesAt) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			lock(organizerId, eventId);
			EventDetail current = mine(organizerId, eventId);
			if (!"APPROVED".equals(current.status())) {
				throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
			}
			if (Instant.now().isBefore(current.saleClosesAt())) {
				throw new ApiException(HttpStatus.CONFLICT, "SALE_NOT_CLOSED");
			}
			if (sales.of(eventId).committed() >= catalog.capacityOf(eventId)) {
				throw new ApiException(HttpStatus.CONFLICT, "SOLD_OUT");
			}
			calendar.requireValidWindow(opensAt, closesAt, current.startsAt());
			calendar.requireFuture(opensAt);
			calendar.requireApart(eventId, opensAt, closesAt);
			jdbc.sql("UPDATE event SET sale_opens_at = ?, sale_closes_at = ? WHERE id = ?")
					.params(Timestamp.from(opensAt), Timestamp.from(closesAt), eventId).update();
		});
		return mine(organizerId, eventId);
	}

	/** Serializes this with an administrator's decision on the same event. */
	private void lock(long organizerId, long eventId) {
		jdbc.sql("SELECT id FROM event WHERE id = ? AND organizer_id = ? FOR UPDATE").params(eventId, organizerId)
				.query(Long.class).optional();
	}

	// ------------------------------------------------------------------ validation

	private static final Set<String> CATEGORIES = Set.of("MUSIC", "THEATRE", "DANCE", "SPORT", "OTHER");

	private void validate(EventRequest request) {
		if (!CATEGORIES.contains(request.categoryOrDefault())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY");
		}
		if (!catalog.venueExists(request.venueId())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VENUE");
		}
		calendar.requireValidWindow(request.saleOpensAt(), request.saleClosesAt(), request.startsAt());
		Map<Long, VenueZone> zonesOfVenue = new HashMap<>();
		catalog.zonesOfVenue(request.venueId()).forEach(z -> zonesOfVenue.put(z.id(), z));
		Set<Long> seen = new HashSet<>();
		for (ZoneRequest zone : request.zones()) {
			VenueZone known = zonesOfVenue.get(zone.zoneId());
			boolean valid = known != null && seen.add(zone.zoneId());
			if (valid && "SEATED".equals(known.type())) {
				valid = zone.capacity() == null;
			}
			else if (valid) {
				valid = zone.capacity() != null && zone.capacity() > 0;
			}
			if (!valid) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ZONES");
			}
		}
	}

	private void insertZones(long eventId, List<ZoneRequest> zones) {
		for (ZoneRequest zone : zones) {
			BigDecimal price = zone.price().setScale(2, java.math.RoundingMode.UNNECESSARY);
			jdbc.sql("INSERT INTO event_zone (event_id, zone_id, price, capacity) VALUES (?, ?, ?, ?)")
					.params(eventId, zone.zoneId(), price, zone.capacity()).update();
		}
	}

}
