package com.necocasino.rounds;

import org.springframework.stereotype.Component;

import org.springframework.scheduling.annotation.Scheduled;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Settles the rounds players left, each in its own transaction so that one failing doesn't hold back the rest. */
@Component
public class RoundSweep {

    private static final Logger log = LoggerFactory.getLogger(RoundSweep.class);

    private final Clock clock;
    private final RoundService roundService;
    private final RoundRepository roundRepository;

    public RoundSweep(Clock clock, RoundService roundService, RoundRepository roundRepository) {
        this.clock = clock;
        this.roundService = roundService;
        this.roundRepository = roundRepository;
    }

    @Scheduled(fixedDelay = 30, timeUnit = TimeUnit.SECONDS)
    public void settleExpired() {
        settle(roundRepository.findExpired(clock.instant()));
    }

    /** Settles that player's now, so a request never meets a round the schedule hasn't reached. */
    public void settleExpired(String userId) {
        settle(roundRepository.findExpired(userId, clock.instant()));
    }

    private void settle(List<Round> expired) {
        for (Round round : expired) {
            try {
                roundService.expire(round.userId(), round.id());
            } catch (RuntimeException ex) {
                log.error("Round {} couldn't be settled", round.id(), ex);
            }
        }
    }
}
