package com.tikka.booking;

/**
 * Implemented by whoever knows what PostgreSQL has sold or is charging. Called when Redis comes back
 * empty, before any reservation is accepted: PostgreSQL has the last word.
 */
public interface StateRecovery {

	void restore(HoldsRestorer redis);

}
