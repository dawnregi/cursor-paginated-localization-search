package com.example.locsearch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LocsearchApplication {

	public static void main(String[] args) {
		SpringApplication.run(LocsearchApplication.class, args);
	}

}
