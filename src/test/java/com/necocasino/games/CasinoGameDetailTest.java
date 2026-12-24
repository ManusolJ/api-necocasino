package com.necocasino.games;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A game's screen offers only what the catalogue lets anyone play. */
class CasinoGameDetailTest {

    @Test
    void offersOnlyTheEntriesAnAdminAllows() {
        CasinoGameSummary summary = new CasinoGameSummary(
            "laser_duel", "Duelo", "", "skill", Instant.EPOCH, new CasinoGameSummary.Players(2, 2), "high", false, 0,
            false);

        CasinoGameDetail detail = CasinoGameDetail.of(new Game(summary, "", 1000, 5000, false), new LaserDuelRules());

        assertThat(detail.rules()).containsEntry("entries", List.of(1000)).containsKey("pickSeconds");
    }
}
