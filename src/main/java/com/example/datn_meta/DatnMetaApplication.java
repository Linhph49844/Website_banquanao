package com.example.datn_meta;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJpaRepositories(basePackages = "com.example.datn_meta.Repository")
public class DatnMetaApplication {

	public static void main(String[] args) {
		SpringApplication.run(DatnMetaApplication.class, args);
	}

}
