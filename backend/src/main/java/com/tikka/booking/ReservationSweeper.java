package com.tikka.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cleans up expired reservations. Reservations already stop counting at their expiry; this only tidies Redis. */
@Component
class ReservationSweeper {

	private static final Logger log = LoggerFactory.getLogger(ReservationSweeper.class);

	private final RedisReservations store;

	ReservationSweeper(RedisReservations store) {
		this.store = store;
	}

	@Scheduled(fixedDelayString = "${tikka.reservation.sweep-interval:PT1S}")
	void sweep() {
		try {
			while (store.sweep(200) == 200) {
				// more to do
			}
		}
		catch (RuntimeException e) {
			log.warn("Could not sweep expired reservations: {}", e.getMessage());
		}
	}

}
