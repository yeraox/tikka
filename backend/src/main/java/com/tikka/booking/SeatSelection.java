package com.tikka.booking;

import java.util.HashSet;
import java.util.List;

import com.tikka.ApiException;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.SeatInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Checks a choice of numbered seats against the real ones of its zone and the accessibility rules. */
@Component
class SeatSelection {

	/** Far above any purchase limit: a longer list is not a selection, and is not looked up. */
	private static final int LONGEST = 100;

	private final CatalogLookup catalog;

	SeatSelection(CatalogLookup catalog) {
		this.catalog = catalog;
	}

	void check(long zoneId, List<Long> seatIds, Boolean accessibilityDeclared) {
		if (seatIds == null || seatIds.isEmpty() || seatIds.size() > LONGEST || seatIds.contains(null)
				|| new HashSet<>(seatIds).size() != seatIds.size()) {
			throw invalid();
		}
		List<SeatInfo> seats = catalog.seatsOfZone(zoneId, seatIds);
		if (seats.size() != seatIds.size()) {
			throw invalid();
		}
		boolean declared = Boolean.TRUE.equals(accessibilityDeclared);
		for (SeatInfo seat : seats) {
			if (seat.accessible() && !declared) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "ACCESSIBILITY_DECLARATION_REQUIRED");
			}
			if (seat.companionOfSeatId() != null && !seatIds.contains(seat.companionOfSeatId())) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "COMPANION_REQUIRES_ACCESSIBLE_SEAT");
			}
		}
	}

	static ApiException invalid() {
		return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SELECTION");
	}

}
