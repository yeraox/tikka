package com.tikka.booking;

import java.util.List;

/** What a {@link StateRecovery} may write back into Redis. Every call is safe to repeat. */
public interface HoldsRestorer {

	/** The places of a paid order are sold. */
	void restoreSold(String reservationId, String orderId, long eventId, long zoneId, List<Long> seatIds, int quantity);

	/** The places of a pending order are held while it is paid. */
	void restorePending(String reservationId, long accountId, long eventId, long zoneId, List<Long> seatIds,
			int quantity);

}
