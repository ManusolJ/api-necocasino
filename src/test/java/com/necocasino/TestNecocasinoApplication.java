package com.necocasino;

import org.springframework.boot.SpringApplication;

public class TestNecocasinoApplication {

    public static void main(String[] args) {
        SpringApplication.from(NecocasinoApplication::main).with(TestcontainersConfiguration.class).run(args);
    }

}
