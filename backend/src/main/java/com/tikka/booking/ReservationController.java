package com.tikka.booking;

import java.util.List;

import com.tikka.account.AccountPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ReservationController {

	private final ReservationService reservations;

	ReservationController(ReservationService reservations) {
		this.reservations = reservations;
	}

	@PostMapping("/events/{eventId}/checkout")
	ReservationService.Checkout checkout(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable long eventId) {
		return reservations.checkout(buyer.id(), eventId);
	}

	@DeleteMapping("/events/{eventId}/checkout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void leave(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable long eventId) {
		reservations.leave(buyer.id(), eventId);
	}

	@PostMapping("/events/{eventId}/reservations")
	@ResponseStatus(HttpStatus.CREATED)
	ReservationView create(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable long eventId,
			@RequestBody ReservationService.Request request) {
		return reservations.create(buyer.id(), eventId, request);
	}

	@GetMapping("/me/events/{eventId}/purchase")
	ReservationService.Purchase purchase(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable long eventId) {
		return reservations.purchase(buyer.id(), eventId);
	}

	@GetMapping("/reservations")
	List<ReservationView> mine(@AuthenticationPrincipal AccountPrincipal buyer) {
		return reservations.mine(buyer.id());
	}

	@GetMapping("/reservations/{id}")
	ReservationView view(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id) {
		return reservations.view(buyer.id(), id);
	}

	@PostMapping("/reservations/{id}/extend")
	ReservationView extend(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id) {
		return reservations.extend(buyer.id(), id);
	}

	@DeleteMapping("/reservations/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void release(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id) {
		reservations.release(buyer.id(), id);
	}

}
