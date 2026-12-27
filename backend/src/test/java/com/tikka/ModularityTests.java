package com.tikka;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(TikkaApplication.class);

	@Test
	void detectsAllModules() {
		assertThat(modules.stream().map(module -> module.getIdentifier().toString()))
				.containsExactlyInAnyOrder("account", "admin", "booking", "catalog", "order", "organizer", "payment",
						"realtime", "recommendation", "storefront");
	}

	@Test
	void respectsModuleBoundaries() {
		modules.verify();
	}

}
