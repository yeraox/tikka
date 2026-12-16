package com.tikka;

import org.springframework.boot.SpringApplication;

public class TestTikkaApplication {

	public static void main(String[] args) {
		SpringApplication.from(TikkaApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
