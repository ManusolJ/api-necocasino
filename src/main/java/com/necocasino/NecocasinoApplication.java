package com.necocasino;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
@ConfigurationPropertiesScan
public class NecocasinoApplication {

    public static void main(String[] args) {
        SpringApplication.run(NecocasinoApplication.class, args);
    }
}
