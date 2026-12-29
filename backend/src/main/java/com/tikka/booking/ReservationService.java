package com.tikka.booking;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.SaleInfo;
import com.tikka.catalog.CatalogLookup.SeatInfo;
import com.tikka.catalog.CatalogLookup.ZoneInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
class ReservationService {

	/** What a buyer asks for. Numbered zones use {@code seatIds}; general zones use {@code quantity}. */
	record Request(Long zoneId, List<Long> seatIds, Integer quantity, Boolean accessibilityDeclared) {
	}

	private final RedisReservations store;

	private final CatalogLookup catalog;

	private final ReservationProperties properties;

	private final ObjectProvider<BoughtTickets> bought;

	ReservationService(RedisReservations store, CatalogLookup catalog, ReservationProperties properties,
			ObjectProvider<BoughtTickets> bought) {
		this.bought = bought;
		this.store = store;
		this.catalog = catalog;
		this.properties = properties;
	}

	/** The purchase session of an account in an event: reservations made in it end when it ends. */
	record Checkout(long eventId, Instant expiresAt, boolean extended) {
	}

	Checkout checkout(long account, long eventId) {
		onSale(eventId);
		if (alreadyBought(account, eventId) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "ALREADY_PURCHASED_IN_EVENT");
		}
		RedisReservations.Answer answer = store.checkout(account, eventId, properties.duration());
		return new Checkout(eventId, Instant.ofEpochMilli(Long.parseLong(answer.text(0))), "1".equals(answer.text(1)));
	}

	/** Leaving without a reservation ends the session, so the next purchase starts with its full time. */
	void leave(long account, long eventId) {
		store.leave(account, eventId);
	}

	/** The sale lasts from its opening until its closing. */
	private SaleInfo onSale(long eventId) {
		SaleInfo event = catalog.approvedEvent(eventId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		Instant now = Instant.now();
		if (now.isBefore(event.saleOpensAt())) {
			throw new ApiException(HttpStatus.CONFLICT, "SALE_NOT_OPEN");
		}
		if (!now.isBefore(event.saleClosesAt())) {
			throw new ApiException(HttpStatus.CONFLICT, "SALE_CLOSED");
		}
		return event;
	}

	ReservationView create(long account, long eventId, Request request) {
		limitRate(account);
		SaleInfo event = onSale(eventId);
		if (request.zoneId() == null) {
			throw invalidSelection();
		}
		ZoneInfo zone = catalog.zoneOfEvent(eventId, request.zoneId()).orElseThrow(ReservationService::invalidSelection);

		List<Long> seatIds = List.of();
		int quantity;
		int capacity = 0;
		if (zone.seated()) {
			seatIds = checkedSeats(zone, request);
			quantity = seatIds.size();
		}
		else {
			if ((request.seatIds() != null && !request.seatIds().isEmpty()) || request.quantity() == null
					|| request.quantity() < 1) {
				throw invalidSelection();
			}
			quantity = request.quantity();
			capacity = zone.capacity() != null ? zone.capacity() : 0;
		}

		String id = UUID.randomUUID().toString();
		RedisReservations.Answer answer = store.reserve(id, account, eventId, zone.zoneId(), zone.seated(), quantity,
				event.purchaseLimit(), alreadyBought(account, eventId), capacity, properties.duration(), seatIds);
		if (!answer.ok()) {
			throw switch (answer.status()) {
				case "SEATS_UNAVAILABLE" -> new ApiException(HttpStatus.CONFLICT, "SEATS_UNAVAILABLE",
						"unavailableSeatIds", answer.values().stream().map(v -> Long.valueOf(String.valueOf(v))).toList());
				default -> new ApiException(HttpStatus.CONFLICT, answer.status());
			};
		}
		return view(account, id);
	}

	/**
	 * What a buyer has in an event: the limit, what they bought (pending or paid), what they hold and what remains.
	 * There is one purchase per account and event: once bought, nothing remains.
	 */
	record Purchase(int purchaseLimit, int bought, int held, int remaining) {
	}

	Purchase purchase(long account, long eventId) {
		SaleInfo event = catalog.approvedEvent(eventId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
		int boughtPlaces = alreadyBought(account, eventId);
		// A reservation being paid already has its pending order counted as bought.
		int held = mine(account).stream().filter(r -> r.eventId() == eventId && "HELD".equals(r.status()))
				.mapToInt(ReservationView::quantity).sum();
		int remaining = boughtPlaces > 0 ? 0 : Math.max(0, event.purchaseLimit() - held);
		return new Purchase(event.purchaseLimit(), boughtPlaces, held, remaining);
	}

	List<ReservationView> mine(long account) {
		return store.mine(account).stream().map(ReservationView::of).toList();
	}

	ReservationView view(long account, String id) {
		return found(store.view(requireId(id), account));
	}

	ReservationView extend(long account, String id) {
		RedisReservations.Answer answer = store.extend(requireId(id), account, properties.extension());
		if ("EXTENSION_ALREADY_USED".equals(answer.status()) || "PAYMENT_IN_PROGRESS".equals(answer.status())) {
			throw new ApiException(HttpStatus.CONFLICT, answer.status());
		}
		return found(answer);
	}

	void release(long account, String id) {
		requireOk(store.release(requireId(id), account));
	}

	private int alreadyBought(long account, long eventId) {
		BoughtTickets counter = bought.getIfAvailable();
		return counter == null ? 0 : counter.placesOf(account, eventId);
	}

	private void limitRate(long account) {
		long wait = store.millisUntilAllowed(account, properties.rateLimitPerMinute());
		if (wait > 0) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED")
					.withHeader("Retry-After", String.valueOf(Math.max(1, (wait + 999) / 1000)));
		}
	}

	/** Far above any purchase limit: a longer list is not a selection, and is not looked up. */
	private static final int LONGEST_SELECTION = 100;

	/** Validates a numbered-zone selection against the zone's real seats and the accessibility rules. */
	private List<Long> checkedSeats(ZoneInfo zone, Request request) {
		List<Long> seatIds = request.seatIds();
		if (request.quantity() != null || seatIds == null || seatIds.isEmpty() || seatIds.size() > LONGEST_SELECTION
				|| seatIds.contains(null)
				|| new HashSet<>(seatIds).size() != seatIds.size()) {
			throw invalidSelection();
		}
		List<SeatInfo> seats = catalog.seatsOfZone(zone.zoneId(), seatIds);
		if (seats.size() != seatIds.size()) {
			throw invalidSelection();
		}
		boolean declared = Boolean.TRUE.equals(request.accessibilityDeclared());
		for (SeatInfo seat : seats) {
			if (seat.accessible() && !declared) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "ACCESSIBILITY_DECLARATION_REQUIRED");
			}
			if (seat.companionOfSeatId() != null && !seatIds.contains(seat.companionOfSeatId())) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");
			}
		}
		return seatIds;
	}

	private static ReservationView found(RedisReservations.Answer answer) {
		requireOk(answer);
		return ReservationView.of(answer);
	}

	private static void requireOk(RedisReservations.Answer answer) {
		if ("PAYMENT_IN_PROGRESS".equals(answer.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_IN_PROGRESS");
		}
		if (!answer.ok()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND");
		}
	}

	private static String requireId(String id) {
		try {
			return UUID.fromString(id).toString();
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND");
		}
	}

	private static ApiException invalidSelection() {
		return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SELECTION");
	}

}
