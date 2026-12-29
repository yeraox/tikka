package com.tikka.admin;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.tikka.ReadableText;
import com.tikka.ApiException;
import com.tikka.account.AccountRoles;
import com.tikka.account.AccountRoles.Granted;
import com.tikka.booking.ReservationHolds;
import com.tikka.account.AccountPrincipal;
import com.tikka.catalog.CatalogLookup.EventDetail;
import com.tikka.catalog.CatalogLookup.FunctionInfo;
import com.tikka.catalog.EventChanges;
import com.tikka.catalog.EventChanges.Change;
import com.tikka.catalog.EventHistory;
import com.tikka.catalog.EventHistory.Entry;
import com.tikka.catalog.EventPages;
import com.tikka.order.AccountPurchases;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Only for administrators (see SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
class AdminController {

	record RejectRequest(@NotBlank @Size(max = 500) @Pattern(regexp = ReadableText.LINES) String reason) {
	}

	record GrantRequest(@NotBlank @Email String email) {
	}

	record ZoneView(long zoneId, String zoneName, String type, String price, Integer capacity) {
	}

	record Summary(long id, String name, String organizerEmail, String venueName, Instant startsAt, Instant saleOpensAt, Instant saleClosesAt,
			String status) {
	}

	record Detail(long id, String name, String organizerEmail, long venueId, String venueName, String status,
			Instant startsAt, int durationMinutes, Instant saleOpensAt, Instant saleClosesAt, int purchaseLimit, String rejectionReason,
			String cancellationReason, String category, String cover, List<FunctionInfo> functions, List<ZoneView> zones, Change change,
			List<Entry> history) {
	}

	private final EventReview review;

	private final AccountRoles roles;

	private final AccountPurchases purchases;

	private final ReservationHolds holds;

	private final EventChanges changes;

	private final EventHistory history;

	private final EventPages pages;

	AdminController(EventReview review, AccountRoles roles, AccountPurchases purchases, ReservationHolds holds, EventChanges changes,
			EventHistory history, EventPages pages) {
		this.changes = changes;
		this.history = history;
		this.pages = pages;
		this.review = review;
		this.roles = roles;
		this.purchases = purchases;
		this.holds = holds;
	}

	@GetMapping("/events")
	List<Summary> events(@RequestParam(defaultValue = "IN_REVIEW") String status) {
		if (!EventReview.STATUSES.contains(status)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
		}
		return review.withStatus(status).stream().map(AdminController::summary).toList();
	}

	@GetMapping("/events/{id}")
	Detail one(@PathVariable long id) {
		return detail(review.find(id));
	}

	@PostMapping("/events/{id}/approve")
	Detail approve(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		return detail(review.approve(id, me.id()));
	}

	@PostMapping("/events/{id}/reject")
	Detail reject(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id, @Valid @RequestBody RejectRequest request) {
		return detail(review.reject(id, me.id(), request.reason()));
	}

	/** Any event, in any status, as buyers will see it. */
	@GetMapping("/events/{id}/preview")
	EventPages.EventPage preview(@PathVariable long id) {
		return pages.preview(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND"));
	}

	/** Approved events whose organizer asks for changes. */
	@GetMapping("/changes")
	List<Summary> changes() {
		return changes.pending().stream().map(id -> summary(review.find(id))).toList();
	}

	@PostMapping("/events/{id}/changes/accept")
	Detail acceptChanges(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id) {
		changes.accept(id, me.id());
		return detail(review.find(id));
	}

	@PostMapping("/events/{id}/changes/reject")
	Detail rejectChanges(@AuthenticationPrincipal AccountPrincipal me, @PathVariable long id, @Valid @RequestBody RejectRequest request) {
		review.find(id);
		changes.reject(id, me.id(), request.reason());
		return detail(review.find(id));
	}

	@PostMapping("/organizers")
	Granted grant(@Valid @RequestBody GrantRequest request) {
		return roles.grantOrganizer(request.email(), account -> purchases.any(account) || holds.hasLive(account));
	}

	private static Summary summary(EventDetail e) {
		return new Summary(e.id(), e.name(), e.organizerEmail(), e.venueName(), e.startsAt(), e.saleOpensAt(), e.saleClosesAt(), e.status());
	}

	private Detail detail(EventDetail e) {
		return new Detail(e.id(), e.name(), e.organizerEmail(), e.venueId(), e.venueName(), e.status(), e.startsAt(), e.durationMinutes(),
				e.saleOpensAt(), e.saleClosesAt(), e.purchaseLimit(), e.rejectionReason(), e.cancellationReason(), e.category(), e.cover(),
				e.functions(), e.zones().stream()
						.map(z -> new ZoneView(z.zoneId(), z.zoneName(), z.type(), z.price().setScale(2).toPlainString(),
								z.capacity()))
						.toList(), changes.last(e.id()).orElse(null), history.of(e.id()));
	}

}
