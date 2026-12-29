package com.tikka.catalog;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** What each kind of venue can host. */
public final class VenueRules {

	private static final Map<String, List<String>> CATEGORIES = Map.of(
			"STADIUM", List.of("MUSIC", "SPORT", "OTHER"),
			"ARENA", List.of("MUSIC", "DANCE", "SPORT", "OTHER"),
			"ROUND_ARENA", List.of("MUSIC", "OTHER"),
			"THEATRE", List.of("MUSIC", "THEATRE", "DANCE", "OTHER"),
			"CLUB", List.of("MUSIC", "DANCE", "OTHER"),
			"FESTIVAL", List.of("MUSIC", "DANCE", "OTHER"));

	/** Venues where a match is played on the floor. */
	private static final Set<String> WITH_PITCH = Set.of("STADIUM", "ARENA");

	private VenueRules() {
	}

	public static List<String> categoriesOf(String venueType) {
		return CATEGORIES.getOrDefault(venueType, List.of("OTHER"));
	}

	/** In a match the floor is the pitch: nobody stands on it. */
	public static boolean sellsTheFloor(String venueType, String category) {
		return !("SPORT".equals(category) && WITH_PITCH.contains(venueType));
	}

}
