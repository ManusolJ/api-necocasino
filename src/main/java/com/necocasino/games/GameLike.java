package com.necocasino.games;

/** A game's likes after the player changed theirs. */
public record GameLike(
    String kind,
    int likeCount,
    boolean liked
) {

    static GameLike of(Game game) {
        CasinoGameSummary summary = game.summary();

        return new GameLike(summary.kind(), summary.likeCount(), summary.liked());
    }
}
