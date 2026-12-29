package com.tikka.booking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tikka.PaymentApiTest;

/** While a reservation is being paid, its places count once, as bought, and nothing remains (phase 11, case 62). */
class PurchaseWhilePayingTests extends PaymentApiTest {

	private GeneralEvent party;

	private Buyer ana;

	@BeforeEach
	void arrange() {
		party = generalEvent(10);
		fixtures.purchaseLimit(party.eventId(), 4);
		ana = newBuyer();
	}

	private void assertPurchase(long eventId, int bought, int held, int remaining) {
		assertThat(purchaseStatus(ana, eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo(
				"{\"purchaseLimit\": 4, \"bought\": %d, \"held\": %d, \"remaining\": %d}"
						.formatted(bought, held, remaining));
	}

	@Test
	void beforePayingThePlacesAreHeld() {
		reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));

		assertPurchase(party.eventId(), 0, 2, 2);
	}

	@Test
	void generalPlacesBeingPaidCountOnceAsBought() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 2));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);

		assertPurchase(party.eventId(), 2, 0, 0);
		assertThat(text(order(ana, orderId), "$.status")).isEqualTo("PENDING");
	}

	@Test
	void seatsBeingPaidCountOnceAsBought() {
		SeatedEvent show = seatedEvent(5);
		fixtures.purchaseLimit(show.eventId(), 4);
		String reservation = reserved(ana, show.eventId(), seatsBody(show.zoneId(), show.seat(0), show.seat(1)));
		payAccepted(ana, reservation, SILENT_CARD);

		assertPurchase(show.eventId(), 2, 0, 0);
	}

	@Test
	void whenThePendingPaymentIsApprovedThePlacesStillCountOnce() {
		String reservation = reserved(ana, party.eventId(), quantityBody(party.zoneId(), 3));
		String orderId = payAccepted(ana, reservation, SILENT_CARD);
		assertPurchase(party.eventId(), 3, 0, 0);

		assertThat(webhook(orderId, "APPROVED")).hasStatusOk();

		assertPurchase(party.eventId(), 3, 0, 0);
	}

	@Test
	void oncePaidThePlacesStillCountOnce() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 2);

		assertPurchase(party.eventId(), 2, 0, 0);
	}

}
