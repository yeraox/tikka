package com.tikka.booking;

/** Implemented by whoever knows how many places an account already bought, or is paying, for an event. */
public interface BoughtTickets {

	int placesOf(long accountId, long eventId);

}
