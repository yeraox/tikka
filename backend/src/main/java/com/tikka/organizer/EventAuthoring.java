package com.tikka.organizer;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.tikka.ApiException;
import com.tikka.catalog.EventChanges;
import com.tikka.catalog.EventHistory;
import com.tikka.catalog.EventHistory.Action;
import com.tikka.catalog.SaleCalendar;
import com.tikka.catalog.VenueRules;
import com.tikka.order.EventRefunds;
import com.tikka.order.EventSales;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.VenueZone;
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

	private final EventRefunds refunds;

	private final EventHistory history;

	private final EventChanges changes;

	EventAuthoring(JdbcClient jdbc, TransactionTemplate tx, CatalogLookup catalog, SaleCalendar calendar,
			EventSales sales, EventRefunds refunds, EventHistory history, EventChanges changes) {
		this.refunds = refunds;
		this.history = history;
		this.changes = changes;
		this.jdbc = jdbc;
		this.tx = tx;
		this.catalog = catalog;
		this.calendar = calendar;
		this.sales = sales;
	}

	EventDetail create(long organizerId, EventRequest request) {
		validate(request);
		long id = tx.execute(status -> {
			long created = insert(organizerId, request, request.starts().getFirst(), null);
			insertOtherFunctions(organizerId, created, request);
			return created;
		});
		return mine(organizerId, id);
	}

	private void insertOtherFunctions(long organizerId, long mainId, EventRequest request) {
		request.starts().stream().skip(1).forEach(startsAt -> insert(organizerId, request, startsAt, mainId));
	}

	/** A draft with its zones: the event itself, or one more of its functions if it has a main one. */
	private long insert(long organizerId, EventRequest request, Instant startsAt, Long mainId) {
		long id = jdbc.sql("""
				INSERT INTO event (venue_id, organizer_id, name, starts_at, duration_minutes, sale_opens_at, sale_closes_at, status,
				                   purchase_limit, category, cover, main_id)
				VALUES (?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?) RETURNING id""")
				.params(request.venueId(), organizerId, request.name().trim(), Timestamp.from(startsAt), request.durationOrDefault(),
						Timestamp.from(request.saleOpensAt()), Timestamp.from(request.saleClosesAt()), request.purchaseLimit(),
						request.categoryOrDefault(), request.cover(), mainId)
				.query(Long.class).single();
		insertZones(id, request.zones());
		return id;
	}

	/** The event if it is this organizer's; anything else looks like an event that does not exist. */
	EventDetail mine(long organizerId, long eventId) {
		return catalog.eventDetail(eventId).filter(e -> e.organizerId() == organizerId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

	List<EventDetail> mine(long organizerId) {
		return catalog.eventIdsOfOrganizer(organizerId).stream().map(id -> mine(organizerId, id)).toList();
	}

	/** Drafts and rejected events change in everything; from the moment an event is in review, in nothing. */
	EventDetail update(long organizerId, long eventId, EventRequest request) {
		tx.executeWithoutResult(status -> {
			locked(organizerId, eventId, "EVENT_NOT_EDITABLE", "DRAFT", "REJECTED");
			validate(request);
			jdbc.sql("""
					UPDATE event SET venue_id = ?, name = ?, starts_at = ?, duration_minutes = ?, sale_opens_at = ?, sale_closes_at = ?,
					                 purchase_limit = ?, category = ?, cover = ?
					WHERE id = ?""")
					.params(request.venueId(), request.name().trim(), Timestamp.from(request.starts().getFirst()),
							request.durationOrDefault(), Timestamp.from(request.saleOpensAt()), Timestamp.from(request.saleClosesAt()), request.purchaseLimit(),
							request.categoryOrDefault(), request.cover(), eventId)
					.update();
			deleteFunctions(eventId);
			insertZones(eventId, request.zones());
			insertOtherFunctions(organizerId, eventId, request);
		});
		return mine(organizerId, eventId);
	}

	/** Only what nobody else has seen as good: a draft or a rejected event. */
	void delete(long organizerId, long eventId) {
		tx.executeWithoutResult(status -> {
			locked(organizerId, eventId, "INVALID_STATE", "DRAFT", "REJECTED");
			deleteFunctions(eventId);
			jdbc.sql("DELETE FROM event WHERE id = ?").param(eventId).update();
		});
	}

	/** The zones of every function, and every function but the main one. */
	private void deleteFunctions(long eventId) {
		jdbc.sql("DELETE FROM event_zone WHERE event_id IN (SELECT id FROM event WHERE series_id = ?)").param(eventId).update();
		jdbc.sql("DELETE FROM event WHERE main_id = ?").param(eventId).update();
	}

	/** From here on the hours of its sale are taken, until it is rejected or taken back. */
	EventDetail submit(long organizerId, long eventId) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			EventDetail current = locked(organizerId, eventId, "INVALID_STATE", "DRAFT", "REJECTED");
			calendar.requireFuture(current.saleOpensAt());
			calendar.requireFree(current);
			jdbc.sql("UPDATE event SET status = 'IN_REVIEW', rejection_reason = NULL WHERE series_id = ?").param(eventId).update();
			history.add(eventId, organizerId, Action.SUBMITTED, null);
		});
		return mine(organizerId, eventId);
	}

	/** Back to draft, also when its sale hour went by waiting for an answer. */
	EventDetail withdraw(long organizerId, long eventId) {
		tx.executeWithoutResult(status -> {
			locked(organizerId, eventId, "INVALID_STATE", "IN_REVIEW");
			jdbc.sql("UPDATE event SET status = 'DRAFT' WHERE series_id = ?").param(eventId).update();
			history.add(eventId, organizerId, Action.WITHDRAWN, null);
		});
		return mine(organizerId, eventId);
	}

	/** A new sale window for what is left. It needs no review: nothing of what was approved changes but the hours. */
	EventDetail reopen(long organizerId, long eventId, Instant opensAt, Instant closesAt) {
		tx.executeWithoutResult(status -> {
			calendar.lockOpenings();
			EventDetail current = locked(organizerId, eventId, "INVALID_STATE", "APPROVED");
			if (Instant.now().isBefore(current.saleClosesAt())) {
				throw new ApiException(HttpStatus.CONFLICT, "SALE_NOT_CLOSED");
			}
			if (sales.of(eventId).committed() >= catalog.capacityOf(eventId)) {
				throw new ApiException(HttpStatus.CONFLICT, "SOLD_OUT");
			}
			calendar.requireValidWindow(opensAt, closesAt, current.startsAt(), current.functions().size());
			calendar.requireFuture(opensAt);
			calendar.requireSaleFree(eventId, opensAt, closesAt);
			jdbc.sql("UPDATE event SET sale_opens_at = ?, sale_closes_at = ?, reopened = TRUE WHERE series_id = ?")
					.params(Timestamp.from(opensAt), Timestamp.from(closesAt), eventId).update();
			history.add(eventId, organizerId, Action.REOPENED, null);
		});
		return mine(organizerId, eventId);
	}

	/** An approved event is called off, before its first function: every purchase is given back. */
	EventDetail cancel(long organizerId, long eventId, String reason) {
		Runnable afterCommit = tx.execute(status -> {
			EventDetail current = locked(organizerId, eventId, "INVALID_STATE", "APPROVED");
			if (!Instant.now().isBefore(current.startsAt())) {
				throw new ApiException(HttpStatus.CONFLICT, "EVENT_STARTED");
			}
			jdbc.sql("UPDATE event SET status = 'CANCELLED', cancellation_reason = ? WHERE series_id = ?")
					.params(reason.trim(), eventId).update();
			changes.drop(eventId);
			history.add(eventId, organizerId, Action.CANCELLED, reason.trim());
			return refunds.giveBackAll(eventId);
		});
		afterCommit.run();
		return mine(organizerId, eventId);
	}

	/**
	 * The event, the rows of its functions locked until the transaction ends so that an administrator's decision waits its turn: 404 if it
	 * is not this organizer's, 409 with {@code refusal} if it is in none of those statuses.
	 */
	private EventDetail locked(long organizerId, long eventId, String refusal, String... statuses) {
		jdbc.sql("SELECT id FROM event WHERE series_id = ? AND organizer_id = ? ORDER BY id FOR UPDATE").params(eventId, organizerId)
				.query(Long.class).list();
		EventDetail current = mine(organizerId, eventId);
		if (!List.of(statuses).contains(current.status())) {
			throw new ApiException(HttpStatus.CONFLICT, refusal);
		}
		return current;
	}

	// ------------------------------------------------------------------ validation

	private void validate(EventRequest request) {
		String venueType = catalog.venueType(request.venueId())
				.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_VENUE"));
		if (!VenueRules.categoriesOf(venueType).contains(request.categoryOrDefault())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY");
		}
		List<Instant> starts = request.starts();
		calendar.requireValidWindow(request.saleOpensAt(), request.saleClosesAt(), starts.getFirst(), starts.size());
		calendar.requireValidFunctions(starts, request.durationOrDefault());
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
				valid = zone.capacity() != null && zone.capacity() > 0
						&& VenueRules.sellsTheFloor(venueType, request.categoryOrDefault());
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
