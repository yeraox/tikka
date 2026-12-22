package com.tikka.catalog;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
class Zone {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private String type;

	protected Zone() {
	}

	Long getId() {
		return id;
	}

	String getName() {
		return name;
	}

	String getType() {
		return type;
	}

}
