package com.necocasino;

import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.DynamicPropertyRegistrar;

import org.testcontainers.utility.MountableFile;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A Postgres 17 holding the bot's schema, copied from its migrations. The API connects as its own role, so the grants the
 * bot gives it are under test too.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

    @Bean
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:17")
            .withDatabaseName("necobot")
            .withCopyFileToContainer(
                MountableFile.forClasspathResource("db/bot/"),
                "/docker-entrypoint-initdb.d/");
    }

    @Bean
    DynamicPropertyRegistrar datasourceProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> "necobot_casino");
            registry.add("spring.datasource.password", () -> "casino");
        };
    }

    @Bean
    BotDatabase botDatabase(PostgreSQLContainer postgres) {
        return new BotDatabase(postgres);
    }
}
