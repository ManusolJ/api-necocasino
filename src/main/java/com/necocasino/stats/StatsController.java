package com.necocasino.stats;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Pattern;

import java.security.Principal;
import java.time.Clock;

/** How players are doing: their own results, and the weekly leaderboards. */
@RestController
@RequestMapping(path = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class StatsController {

    private final Clock clock;
    private final StatsService statsService;

    public StatsController(Clock clock, StatsService statsService) {
        this.clock = clock;
        this.statsService = statsService;
    }

    /** The player's own results in each game, since they started. */
    @GetMapping("/stats")
    public ResponseEntity<PlayerStats> stats(Principal principal) {
        return ResponseEntity.ok(statsService.getStats(principal.getName()));
    }

    /** This week's best players, in one game or in all of them. */
    @GetMapping("/leaderboards")
    public ResponseEntity<Leaderboard> leaderboard(
        Principal principal,
        @RequestParam(required = false) @Pattern(regexp = "[a-z0-9_]+") String game,
        @RequestParam(required = false) String by) {
        return ResponseEntity.ok(statsService.getLeaderboard(principal.getName(), game, by, clock.instant()));
    }
}
