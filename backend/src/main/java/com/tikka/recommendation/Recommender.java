package com.tikka.recommendation;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.tikka.booking.ZoneOccupancy;
import com.tikka.catalog.CatalogLookup;
import com.tikka.catalog.CatalogLookup.EventZoneInfo;
import com.tikka.catalog.CatalogLookup.SeatInfo;
import org.springframework.stereotype.Component;

/**
 * Picks the best places for a buyer's preferences (scoring in docs/fases/fase-7.md). It reads the live
 * availability, so asking again after someone else took the best option gives the next best one.
 * Arithmetic in BigDecimal so a score that lands exactly on a rounding boundary rounds as written.
 */
@Component
class Recommender {

	record Preferences(int quantity, BigDecimal budget, boolean accessible, int limit) {
	}

	record SeatRef(long id, String row, int number) {
	}

	record Proposal(long zoneId, String zoneName, int quantity, BigDecimal pricePerPlace, BigDecimal total,
			BigDecimal score, List<SeatRef> seats) {
	}

	private static final MathContext MATH = MathContext.DECIMAL64;

	private static final BigDecimal HALF = new BigDecimal("0.5");

	private static final BigDecimal QUALITY_WEIGHT = new BigDecimal("0.5");

	private static final BigDecimal FRONT_WEIGHT = new BigDecimal("0.3");

	private static final BigDecimal CENTER_WEIGHT = new BigDecimal("0.2");

	private static final BigDecimal GENERAL_POSITION = new BigDecimal("0.25");

	private final CatalogLookup catalog;

	private final ZoneOccupancy occupancy;

	Recommender(CatalogLookup catalog, ZoneOccupancy occupancy) {
		this.catalog = catalog;
		this.occupancy = occupancy;
	}

	/** A candidate before it is chosen; {@code firstSeat} breaks ties. */
	private record Candidate(Proposal proposal, long firstSeat) {
	}

	List<Proposal> recommend(long eventId, Preferences wanted) {
		List<EventZoneInfo> zones = catalog.zonesOfEvent(eventId);
		BigDecimal highest = zones.stream().map(EventZoneInfo::price).max(Comparator.naturalOrder())
				.orElse(BigDecimal.ZERO);
		List<Candidate> candidates = new ArrayList<>();
		for (EventZoneInfo zone : zones) {
			BigDecimal total = zone.price().multiply(BigDecimal.valueOf(wanted.quantity()));
			if (wanted.budget() != null && total.compareTo(wanted.budget()) > 0) {
				continue;
			}
			BigDecimal quality = highest.signum() == 0 ? BigDecimal.ZERO : zone.price().divide(highest, MATH);
			if (zone.seated()) {
				seatedCandidates(eventId, zone, quality, total, wanted, candidates);
			}
			else if (!wanted.accessible()) {
				generalCandidate(eventId, zone, quality, total, wanted, candidates);
			}
		}
		candidates.sort(Comparator.<Candidate, BigDecimal>comparing(c -> c.proposal().score()).reversed()
				.thenComparingLong(c -> c.proposal().zoneId()).thenComparingLong(Candidate::firstSeat));
		List<Proposal> chosen = new ArrayList<>();
		Set<Long> used = new HashSet<>();
		for (Candidate candidate : candidates) {
			if (chosen.size() == wanted.limit()) {
				break;
			}
			List<Long> seats = candidate.proposal().seats().stream().map(SeatRef::id).toList();
			if (seats.stream().anyMatch(used::contains)) {
				continue;
			}
			used.addAll(seats);
			chosen.add(candidate.proposal());
		}
		return chosen;
	}

	private void generalCandidate(long eventId, EventZoneInfo zone, BigDecimal quality, BigDecimal total,
			Preferences wanted, List<Candidate> out) {
		ZoneOccupancy.Taken taken = occupancy.of(eventId, zone.zoneId());
		int capacity = zone.capacity() != null ? zone.capacity() : 0;
		if (capacity - taken.heldPlaces() - taken.soldPlaces() < wanted.quantity()) {
			return;
		}
		BigDecimal score = QUALITY_WEIGHT.multiply(quality).add(GENERAL_POSITION);
		out.add(new Candidate(proposal(zone, wanted, total, score, List.of()), Long.MAX_VALUE));
	}

	private void seatedCandidates(long eventId, EventZoneInfo zone, BigDecimal quality, BigDecimal total,
			Preferences wanted, List<Candidate> out) {
		ZoneOccupancy.Taken taken = occupancy.of(eventId, zone.zoneId());
		List<SeatInfo> all = catalog.seatsOfZone(zone.zoneId());
		if (all.isEmpty()) {
			return;
		}
		BigDecimal minX = x(all.get(0)), maxX = minX, minY = y(all.get(0)), maxY = minY;
		for (SeatInfo seat : all) {
			minX = minX.min(x(seat));
			maxX = maxX.max(x(seat));
			minY = minY.min(y(seat));
			maxY = maxY.max(y(seat));
		}
		Map<String, List<SeatInfo>> rows = new TreeMap<>();
		for (SeatInfo seat : all) {
			if (!taken.seatIds().contains(seat.id()) && suitable(seat, wanted.accessible())) {
				rows.computeIfAbsent(seat.row(), key -> new ArrayList<>()).add(seat);
			}
		}
		for (List<SeatInfo> row : rows.values()) {
			row.sort(Comparator.comparingInt(SeatInfo::number));
			for (int start = 0; start + wanted.quantity() <= row.size(); start++) {
				List<SeatInfo> group = row.subList(start, start + wanted.quantity());
				if (!together(group) || (wanted.accessible() && !validAccessibleGroup(group))) {
					continue;
				}
				BigDecimal x = average(group, true), y = average(group, false);
				BigDecimal front = maxY.compareTo(minY) == 0 ? BigDecimal.ONE
						: BigDecimal.ONE.subtract(y.subtract(minY).divide(maxY.subtract(minY), MATH));
				BigDecimal halfWidth = maxX.subtract(minX).multiply(HALF);
				BigDecimal center = halfWidth.signum() == 0 ? BigDecimal.ONE
						: BigDecimal.ONE.subtract(x.subtract(minX.add(maxX).multiply(HALF)).abs().divide(halfWidth, MATH));
				BigDecimal score = QUALITY_WEIGHT.multiply(quality).add(FRONT_WEIGHT.multiply(front))
						.add(CENTER_WEIGHT.multiply(center));
				List<SeatRef> seats = group.stream().map(s -> new SeatRef(s.id(), s.row(), s.number())).toList();
				long first = group.stream().mapToLong(SeatInfo::id).min().orElseThrow();
				out.add(new Candidate(proposal(zone, wanted, total, score, seats), first));
			}
		}
	}

	/** Accessible seats and their companions are kept for those who need them. */
	private static boolean suitable(SeatInfo seat, boolean accessibleWanted) {
		boolean special = seat.accessible() || seat.companionOfSeatId() != null;
		return accessibleWanted == special;
	}

	/** One next to the other: consecutive numbers with no aisle in between. */
	private static boolean together(List<SeatInfo> group) {
		for (int i = 1; i < group.size(); i++) {
			SeatInfo seat = group.get(i), previous = group.get(i - 1);
			if (seat.number() != previous.number() + 1 || seat.block() != previous.block()) {
				return false;
			}
		}
		return true;
	}

	/** At least one accessible seat, and no companion without its accessible seat. */
	private static boolean validAccessibleGroup(List<SeatInfo> group) {
		Set<Long> ids = new HashSet<>();
		group.forEach(seat -> ids.add(seat.id()));
		boolean hasAccessible = group.stream().anyMatch(SeatInfo::accessible);
		boolean companionsAccompanied = group.stream()
				.allMatch(seat -> seat.companionOfSeatId() == null || ids.contains(seat.companionOfSeatId()));
		return hasAccessible && companionsAccompanied;
	}

	private static Proposal proposal(EventZoneInfo zone, Preferences wanted, BigDecimal total, BigDecimal score,
			List<SeatRef> seats) {
		return new Proposal(zone.zoneId(), zone.name(), wanted.quantity(), zone.price().setScale(2, RoundingMode.HALF_UP),
				total.setScale(2, RoundingMode.HALF_UP), score.setScale(3, RoundingMode.HALF_UP), seats);
	}

	private static BigDecimal x(SeatInfo seat) {
		return BigDecimal.valueOf(seat.x());
	}

	private static BigDecimal y(SeatInfo seat) {
		return BigDecimal.valueOf(seat.y());
	}

	private static BigDecimal average(List<SeatInfo> group, boolean horizontal) {
		BigDecimal sum = BigDecimal.ZERO;
		for (SeatInfo seat : group) {
			sum = sum.add(horizontal ? x(seat) : y(seat));
		}
		return sum.divide(BigDecimal.valueOf(group.size()), MATH);
	}

}
