package com.tikka.booking;

import java.util.List;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.ZoneInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Places that go straight from free to sold, or back, without a reservation: an order that is already paid moves. */
@Component
public class SoldPlaces {

	private final RedisReservations store;

	private final CatalogLookup catalog;

	private final SeatSelection selection;

	SoldPlaces(RedisReservations store, CatalogLookup catalog, SeatSelection selection) {
		this.store = store;
		this.catalog = catalog;
		this.selection = selection;
	}

	/**
	 * Sells {@code quantity} places of the zone to the order, all or none. 400 if the choice is not valid, 409 if some
	 * place is not free. {@code seatIds} is null in a general zone.
	 */
	public void take(String orderId, long eventId, long zoneId, int quantity, List<Long> seatIds, Boolean accessibilityDeclared) {
		ZoneInfo zone = catalog.zoneOfEvent(eventId, zoneId).orElseThrow(SeatSelection::invalid);
		if (zone.seated()) {
			selection.check(zoneId, seatIds, accessibilityDeclared);
			if (seatIds.size() != quantity) {
				throw SeatSelection.invalid();
			}
		}
		else if (seatIds != null && !seatIds.isEmpty()) {
			throw SeatSelection.invalid();
		}
		RedisReservations.Answer answer = store.take(orderId, eventId, zoneId, zone.seated(), quantity,
				zone.capacity() == null ? 0 : zone.capacity(), zone.seated() ? seatIds : List.of());
		if (!answer.ok()) {
			throw switch (answer.status()) {
				case "SEATS_UNAVAILABLE" -> new ApiException(HttpStatus.CONFLICT, "SEATS_UNAVAILABLE",
						"unavailableSeatIds", answer.values().stream().map(v -> Long.valueOf(String.valueOf(v))).toList());
				case "ALREADY_TAKEN" -> new ApiException(HttpStatus.CONFLICT, "INVALID_STATE");
				default -> new ApiException(HttpStatus.CONFLICT, answer.status());
			};
		}
	}

	/** The places the order had in that event are free again. Safe to repeat. */
	public void giveBack(String orderId, long eventId, long zoneId, int quantity, List<Long> seatIds) {
		store.giveBack(orderId, eventId, zoneId, quantity, seatIds);
	}

}
