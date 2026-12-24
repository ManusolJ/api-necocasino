package com.necocasino.stats;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.json.JsonMapper;

import com.necocasino.games.GameRules;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

/** Counts how the settled rounds ended. Nothing is stored for it: the rounds are kept forever. */
@Repository
public class StatsRepository {

    private static final String FIND_BY_PLAYER =
        """
            SELECT g.kind, g.name, s.wins, s.losses, s.pushes
            FROM (
                SELECT game,
                       count(*) FILTER (WHERE prize_chips > staked_chips) AS wins,
                       count(*) FILTER (WHERE prize_chips < staked_chips) AS losses,
                       count(*) FILTER (WHERE prize_chips = staked_chips) AS pushes
                FROM casino_rounds
                WHERE user_id = :userId AND state = 'settled'
                GROUP BY game
            ) s
            JOIN casino_games g ON g.kind = s.game
            WHERE NOT g.hidden OR :withHidden
            ORDER BY g.name
            """;

    private static final String FIND_STANDINGS =
        """
            SELECT p.user_id, p.display_name, p.avatar_url, s.wins, s.losses, s.staked_chips
            FROM (
                SELECT r.user_id,
                       count(*) FILTER (WHERE r.prize_chips > r.staked_chips AND r.comparable) AS wins,
                       count(*) FILTER (WHERE r.prize_chips < r.staked_chips AND r.comparable) AS losses,
                       sum(r.staked_chips) AS staked_chips
                FROM (
                    SELECT user_id, game, staked_chips, prize_chips,
                           COALESCE(
                               data @@ CAST(CAST(:comparableRounds AS jsonb) ->> game AS jsonpath),
                               TRUE) AS comparable
                    FROM casino_rounds
                    WHERE state = 'settled' AND settled_at >= :since
                ) r
                JOIN casino_games g ON g.kind = r.game
                WHERE g.kind = :game OR (CAST(:game AS text) IS NULL AND NOT g.hidden)
                GROUP BY r.user_id
            ) s
            JOIN casino_players p ON p.user_id = s.user_id
            WHERE p.blocked_at IS NULL
            """;

    private final JdbcClient db;
    private final String comparableRounds;

    public StatsRepository(JdbcClient db, JsonMapper jsonMapper, List<GameRules> rules) {
        this.db = db;
        this.comparableRounds = jsonMapper.writeValueAsString(
            rules
                .stream()
                .filter(game -> game.comparableRounds() != null)
                .collect(Collectors.toMap(GameRules::kind, GameRules::comparableRounds)));
    }

    /** The player's results in each game they have played, ever. */
    List<GameStats> findByPlayer(String userId, boolean withHidden) {
        return db
            .sql(FIND_BY_PLAYER)
            .param("userId", userId)
            .param("withHidden", withHidden)
            .query(GameStats.class)
            .list();
    }

    /**
     * What everyone has done since then in that game, or in every game shown when it is null. Only the rounds a game calls
     * comparable count as won or lost; the chips of all of them count. Blocked players are left out.
     */
    List<Standing> findStandings(String game, Instant since) {
        return db
            .sql(FIND_STANDINGS)
            .param("game", game)
            .param("comparableRounds", comparableRounds)
            .param("since", since.atOffset(ZoneOffset.UTC))
            .query(Standing.class)
            .list();
    }
}
