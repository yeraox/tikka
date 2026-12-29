package com.tikka.order;

import java.time.Instant;
import java.util.List;

/** What the API shows about orders and tickets. */
final class OrderViews {

	private OrderViews() {
	}

	record TicketView(String code, String orderId, long eventId, String eventName, Instant startsAt, String zoneName,
			String row, Integer number, int durationMinutes, String category, String cover, String venueName, String venueType,
			long zoneId, Long seatId) {
	}

	/** A purchase whose money was given back; {@code reason} is that of the event, if it was cancelled. */
	record RefundView(String orderId, String eventName, Instant startsAt, int quantity, String amount, String reason) {
	}

	record OrderView(String id, String status, String reservationId, long eventId, long zoneId, int quantity,
			String amount, int attempt, String cardLast4, List<TicketView> tickets) {
	}

}
