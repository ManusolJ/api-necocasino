package com.necocasino.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

/** The source of every draw. */
@Configuration
public class RandomConfig {

    @Bean
    RandomGenerator random() {
        return new SecureRandom();
    }
}
