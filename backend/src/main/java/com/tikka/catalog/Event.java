package com.tikka.catalog;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
class Event {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "venue_id")
	private Venue venue;

	private String name;

	private Instant startsAt;

	private Instant saleOpensAt;

	private Instant saleClosesAt;

	private String status;

	private String category;

	private int purchaseLimit;

	private int durationMinutes;

	private String cover;

	protected Event() {
	}

	Long getId() {
		return id;
	}

	String getStatus() {
		return status;
	}

	Venue getVenue() {
		return venue;
	}

	int getPurchaseLimit() {
		return purchaseLimit;
	}

	String getCategory() {
		return category;
	}

	String getName() {
		return name;
	}

	Instant getStartsAt() {
		return startsAt;
	}

	Instant getSaleClosesAt() {
		return saleClosesAt;
	}

	Instant getSaleOpensAt() {
		return saleOpensAt;
	}

	int getDurationMinutes() {
		return durationMinutes;
	}

	String getCover() {
		return cover;
	}

}
