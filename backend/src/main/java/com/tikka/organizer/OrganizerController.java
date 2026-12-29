package com.tikka.organizer;

import java.math.BigDecimal;
import org.springframework.web.bind.annotation.RequestParam;
import com.tikka.catalog.SaleCalendar.Taken;
import com.tikka.catalog.SaleCalendar;
import com.tikka.catalog.EventChanges.Change;
import com.tikka.catalog.EventChanges;
import com.tikka.ApiException;
import java.util.HashMap;
import java.time.Duration;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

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
import org.springframework.web.bind.annotation.DeleteMapping;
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
			@NotEmpty List<@NotNull @Valid ZoneRequest> zones, String category, @Min(15) @Max(1440) Integer durationMinutes,
			@Size(max = 9) List<@NotNull Instant> otherDates,
			@Pattern(regexp = "(music|theatre|dance|sport|other)-[1-3]") String cover) {

		/** Optional: an event without one is OTHER. */
		String categoryOrDefault() {
			return category == null ? "OTHER" : category;
		}

		int durationOrDefault() {
			return durationMinutes == null ? 120 : durationMinutes;
		}

		/** When each function starts, in order. */
		List<Instant> starts() {
			return Stream.concat(Stream.of(startsAt), otherDates == null ? Stream.empty() : otherDates.stream()).sorted().toList();
		}
	}

	record CancelRequest(@NotBlank @Size(max = 500) @Pattern(regexp = ReadableText.LINES) String reason) {
	}

	record PriceRequest(@NotNull Long zoneId, @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal price) {
	}

	record ChangeRequest(@NotBlank @Size(max = 150) @Pattern(regexp = ReadableText.LINE) String name,
			@NotEmpty @Size(max = 10) List<@NotNull Instant> starts, @NotEmpty List<@NotNull @Valid PriceRequest> prices,
			@NotBlank @Size(max = 500) @Pattern(regexp = ReadableText.LINES) String reason) {
	}

	/** Which hours are taken, never by whom. */
	record CalendarView(List<Taken> sales, List<Taken> venue) {
	}

	private static final Duration LONGEST_CALENDAR = Duration.ofDays(62);

	record ReopenRequest(@NotNull Instant saleOpensAt, @NotNull Instant saleClosesAt) {
	}

	/** Paid tickets out of all the places on sale, and what they brought in. */
	record SalesView(int sold, int capacity, String revenue) {
	}

	record ZoneView(long zoneId, String zoneName, String type, String price, Integer capacity) {
	}

	record FunctionView(long id, Instant startsAt, int sold, int capacity) {
	}

	record EventView(long id, String name, long venueId, String venueName, String status, Instant startsAt, int durationMinutes,
			Instant saleOpensAt, Instant saleClosesAt, int purchaseLimit, String rejectionReason, String cancellationReason, String category,
			String cover, boolean reopened, Change change, SalesView sales, List<FunctionView> functions, List<ZoneView> zones) {
	}

	private final EventAuthoring events;

	private final CatalogLookup catalog;

	private final EventSales sales;

	private final EventChanges changes;

	private final SaleCalendar calendar;

	OrganizerController(EventAuthoring events, CatalogLookup catalog, EventSales sales, EventChanges changes, SaleCalendar calendar) {
		this.changes = changes;
		this.calendar = calendar;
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

	@PostMapping("/events/{id}/withdraw")
	EventView withdraw(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		return view(events.withdraw(me.id(), id));
	}

	@DeleteMapping("/events/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		events.delete(me.id(), id);
	}

	@PostMapping("/events/{id}/cancel")
	EventView cancel(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id, @Valid @RequestBody CancelRequest request) {
		return view(events.cancel(me.id(), id, request.reason()));
	}

	/** Asks for changes in an approved event. */
	@PostMapping("/events/{id}/changes")
	EventView askForChanges(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id, @Valid @RequestBody ChangeRequest request) {
		Map<Long, BigDecimal> prices = new HashMap<>();
		request.prices().forEach(price -> prices.put(price.zoneId(), price.price().setScale(2, RoundingMode.UNNECESSARY)));
		changes.ask(events.mine(me.id(), id), me.id(), request.name(), request.starts(), prices, request.reason());
		return view(events.mine(me.id(), id));
	}

	@DeleteMapping("/events/{id}/changes")
	EventView withdrawChanges(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		events.mine(me.id(), id);
		changes.withdraw(id, me.id());
		return view(events.mine(me.id(), id));
	}

	/** What was sold in each zone of each function. */
	@GetMapping("/events/{id}/sales")
	List<ZoneSalesView> salesByZone(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		return sales.byZone(events.mine(me.id(), id).id()).stream().map(z -> new ZoneSalesView(z.functionId(), z.zoneId(), z.sold(),
				z.revenue().setScale(2).toPlainString(), z.capacity())).toList();
	}

	record ZoneSalesView(long functionId, long zoneId, int sold, String revenue, int capacity) {
	}

	/** The hours already taken between two moments, to choose others. {@code except} is the event being edited. */
	@GetMapping("/calendar")
	CalendarView calendar(@RequestParam Instant from, @RequestParam Instant to, @RequestParam(defaultValue = "0") long venueId,
			@RequestParam(defaultValue = "0") long except) {
		if (!from.isBefore(to) || Duration.between(from, to).compareTo(LONGEST_CALENDAR) > 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATES");
		}
		return new CalendarView(calendar.sales(from, to, except), calendar.venue(venueId, from, to, except));
	}

	/** A new sale for what is left of an approved event, once the previous one has closed. */
	@PostMapping("/events/{id}/reopen")
	EventView reopen(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id,
			@Valid @RequestBody ReopenRequest request) {
		return view(events.reopen(me.id(), id, request.saleOpensAt(), request.saleClosesAt()));
	}

	private EventView view(EventDetail e) {
		EventSales.Sales sold = sales.of(e.id());
		int capacity = catalog.capacityOf(e.id());
		Map<Long, Integer> byFunction = sales.soldByFunction(e.id());
		SalesView summary = new SalesView(sold.sold(), capacity, sold.revenue().setScale(2).toPlainString());
		return new EventView(e.id(), e.name(), e.venueId(), e.venueName(), e.status(), e.startsAt(), e.durationMinutes(), e.saleOpensAt(), e.saleClosesAt(),
				e.purchaseLimit(), e.rejectionReason(), e.cancellationReason(), e.category(), e.cover(), e.reopened(),
				changes.last(e.id()).orElse(null), summary,
				e.functions().stream().map(f -> new FunctionView(f.id(), f.startsAt(), byFunction.getOrDefault(f.id(), 0),
						capacity / e.functions().size())).toList(), e.zones().stream()
						.map(z -> new ZoneView(z.zoneId(), z.zoneName(), z.type(), z.price().setScale(2).toPlainString(),
								z.capacity()))
						.toList());
	}

}
