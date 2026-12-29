package com.tikka.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.tikka.PaymentApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Phase 11, case 103: an organizer cannot buy or see tickets, so whoever has them stays a buyer. */
class GrantToBuyerWithTicketsTests extends PaymentApiTest {

	private Buyer boss;

	private Buyer ana;

	private GeneralEvent party;

	@BeforeEach
	void arrange() {
		boss = newAccountWithRole("ADMIN");
		ana = newBuyer();
		party = generalEvent(10);
	}

	private MvcTestResult grant() {
		return mvc.perform(as(boss, mvc.post().uri("/api/admin/organizers")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"" + ana.email() + "\"}"));
	}

	private void assertStaysABuyer() {
		assertProblem(grant(), 409, "ACCOUNT_HAS_PURCHASES");
		assertThat(text(mvc.perform(as(ana, mvc.get().uri("/api/auth/me"))), "$.role")).isEqualTo("BUYER");
	}

	@Test
	void someoneWithTicketsCannotBeMadeAnOrganizer() {
		buyPlaces(ana, party.eventId(), party.zoneId(), 1);

		assertStaysABuyer();
		assertThat(mvc.perform(as(ana, mvc.get().uri("/api/tickets")))).hasStatusOk();
	}

	@Test
	void someoneWithAnUnfinishedPurchaseCannotUntilItIsReleased() {
		String reservation = reserved(ana, party.eventId(), "{\"zoneId\": %d, \"quantity\": 1}".formatted(party.zoneId()));

		assertStaysABuyer();

		assertThat(mvc.perform(as(ana, mvc.delete().uri("/api/reservations/{id}", reservation)))).hasStatus(204);
		assertThat(grant()).hasStatusOk();
	}

	@Test
	void someoneWhosePaymentIsBeingAnsweredCannotEither() {
		String reservation = reserved(ana, party.eventId(), "{\"zoneId\": %d, \"quantity\": 1}".formatted(party.zoneId()));
		payAccepted(ana, reservation, SILENT_CARD);

		assertStaysABuyer();
	}

}
