package com.tikka.order;

import java.util.List;
import java.util.UUID;

import com.tikka.ApiException;
import com.tikka.account.AccountPrincipal;
import com.tikka.order.OrderViews.OrderView;
import com.tikka.order.OrderViews.TicketView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class OrderController {

	record PayRequest(@NotBlank @Pattern(regexp = "\\d{13,19}") String cardNumber) {
	}

	private final OrderService orders;

	OrderController(OrderService orders) {
		this.orders = orders;
	}

	@PostMapping("/reservations/{id}/orders")
	@ResponseStatus(HttpStatus.ACCEPTED)
	OrderView pay(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id,
			@Valid @RequestBody PayRequest request) {
		return orders.pay(buyer.id(), id, request.cardNumber());
	}

	@GetMapping("/orders/{id}")
	OrderView order(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id) {
		try {
			return orders.find(UUID.fromString(id), buyer.id())
					.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND");
		}
	}

	@GetMapping("/tickets")
	List<TicketView> tickets(@AuthenticationPrincipal AccountPrincipal buyer) {
		return orders.ticketsOf(buyer.id());
	}

}
