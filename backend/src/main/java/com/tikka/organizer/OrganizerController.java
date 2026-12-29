package com.tikka.organizer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.tikka.ReadableText;
import com.tikka.account.AccountPrincipal;
import com.tikka.catalog.CatalogLookup;
import com.tikka.order.EventSales;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.VenueInfo;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for organizers (see SecurityConfig). Every event is looked up by id AND owner. */
@RestController
@RequestMapping("/api/organizer")
class OrganizerController {

	record ZoneRequest(@NotNull Long zoneId, @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal price,
			@Max(100_000) Integer capacity) {
	}

	record EventRequest(@NotNull Long venueId, @NotBlank @Size(max = 150) @Pattern(regexp = ReadableText.LINE) String name, @NotNull Instant startsAt,
			@NotNull Instant saleOpensAt, @NotNull Instant saleClosesAt, @NotNull @Min(1) @Max(10) Integer purchaseLimit,
			@NotEmpty List<@NotNull @Valid ZoneRequest> zones, String category) {

		/** Optional: an event without one is OTHER. */
		String categoryOrDefault() {
			return category == null ? "OTHER" : category;
		}
	}

	record ReopenRequest(@NotNull Instant saleOpensAt, @NotNull Instant saleClosesAt) {
	}

	/** Paid tickets out of all the places on sale, and what they brought in. */
	record SalesView(int sold, int capacity, String revenue) {
	}

	record ZoneView(long zoneId, String zoneName, String type, String price, Integer capacity) {
	}

	record EventView(long id, String name, long venueId, String venueName, String status, Instant startsAt,
			Instant saleOpensAt, Instant saleClosesAt, int purchaseLimit, String rejectionReason, String category,
			SalesView sales, List<ZoneView> zones) {
	}

	private final EventAuthoring events;

	private final CatalogLookup catalog;

	private final EventSales sales;

	OrganizerController(EventAuthoring events, CatalogLookup catalog, EventSales sales) {
		this.events = events;
		this.catalog = catalog;
		this.sales = sales;
	}

	@GetMapping("/venues")
	List<VenueInfo> venues() {
		return catalog.venues();
	}

	@PostMapping("/events")
	@ResponseStatus(HttpStatus.CREATED)
	EventView create(@AuthenticationPrincipal AccountPrincipal me, @Valid @RequestBody EventRequest request) {
		return view(events.create(me.id(), request));
	}

	@GetMapping("/events")
	List<EventView> mine(@AuthenticationPrincipal AccountPrincipal me) {
		return events.mine(me.id()).stream().map(this::view).toList();
	}

	@GetMapping("/events/{id}")
	EventView one(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		return view(events.mine(me.id(), id));
	}

	@PutMapping("/events/{id}")
	EventView edit(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id,
			@Valid @RequestBody EventRequest request) {
		return view(events.update(me.id(), id, request));
	}

	@PostMapping("/events/{id}/submit")
	EventView submit(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		return view(events.submit(me.id(), id));
	}

	/** A new sale for what is left of an approved event, once the previous one has closed. */
	@PostMapping("/events/{id}/reopen")
	EventView reopen(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id,
			@Valid @RequestBody ReopenRequest request) {
		return view(events.reopen(me.id(), id, request.saleOpensAt(), request.saleClosesAt()));
	}

	private EventView view(EventDetail e) {
		EventSales.Sales sold = sales.of(e.id());
		SalesView summary = new SalesView(sold.sold(), catalog.capacityOf(e.id()), sold.revenue().setScale(2).toPlainString());
		return new EventView(e.id(), e.name(), e.venueId(), e.venueName(), e.status(), e.startsAt(), e.saleOpensAt(), e.saleClosesAt(),
				e.purchaseLimit(), e.rejectionReason(), e.category(), summary, e.zones().stream()
						.map(z -> new ZoneView(z.zoneId(), z.zoneName(), z.type(), z.price().setScale(2).toPlainString(),
								z.capacity()))
						.toList());
	}

}
