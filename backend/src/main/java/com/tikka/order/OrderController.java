package com.tikka.order;

import java.util.List;
import java.util.UUID;

import com.tikka.ApiException;
import com.tikka.account.AccountPrincipal;
import com.tikka.order.OrderViews.OrderView;
import com.tikka.order.OrderViews.TicketView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

	record ChangeRequest(@NotNull Long eventId, List<Long> seatIds, Boolean accessibilityDeclared) {
	}

	private final OrderService orders;

	private final FunctionChange functions;

	OrderController(OrderService orders, FunctionChange functions) {
		this.functions = functions;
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
		return orders.find(orderId(id), buyer.id())
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
	}

	/** Takes a paid order to another function of the same event. */
	@PostMapping("/orders/{id}/function")
	OrderView changeFunction(@AuthenticationPrincipal AccountPrincipal buyer, @PathVariable String id,
			@Valid @RequestBody ChangeRequest request) {
		return functions.change(buyer.id(), orderId(id), request.eventId(), request.seatIds(), request.accessibilityDeclared());
	}

	private static UUID orderId(String id) {
		try {
			return UUID.fromString(id);
		}
		catch (IllegalArgumentException e) {
			throw new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND");
		}
	}

	@GetMapping("/orders/refunds")
	List<OrderViews.RefundView> refunds(@AuthenticationPrincipal AccountPrincipal buyer) {
		return orders.refundsOf(buyer.id());
	}

	@GetMapping("/tickets")
	List<TicketView> tickets(@AuthenticationPrincipal AccountPrincipal buyer) {
		return orders.ticketsOf(buyer.id());
	}

}
