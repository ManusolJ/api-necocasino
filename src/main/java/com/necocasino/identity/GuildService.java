package com.necocasino.identity;

import org.springframework.stereotype.Service;

import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;

import org.springframework.web.client.RestClientException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps the casino's guild in memory: read from Discord at boot, or on first use if that failed. */
@Service
public class GuildService {

    private static final Logger log = LoggerFactory.getLogger(GuildService.class);

    private final DiscordClient discordClient;

    private volatile DiscordGuild guild;

    public GuildService(DiscordClient discordClient) {
        this.discordClient = discordClient;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadAtBoot() {
        try {
            getGuild();
        } catch (RestClientException ex) {
            log.warn("Could not read the guild from Discord; the next request retries: {}", ex.getMessage());
        }
    }

    public DiscordGuild getGuild() {
        DiscordGuild cached = guild;

        if (cached == null) {
            cached = discordClient.getGuild();
            guild = cached;
        }

        return cached;
    }
}
