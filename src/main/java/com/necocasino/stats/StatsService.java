package com.necocasino.stats;

import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import com.necocasino.config.CasinoProperties;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.games.GameService;
import com.necocasino.wallet.ExchangeProperties;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/** Each player's results, and how they compare with everyone else's this week. */
@Service
public class StatsService {

    private static final int MAX_BOARDS = 100;
    private static final Duration FRESH_FOR = Duration.ofMinutes(1);

    private final GameService gameService;
    private final StatsRepository statsRepository;
    private final CasinoProperties casinoProperties;
    private final ExchangeProperties exchangeProperties;
    private final LeaderboardProperties leaderboardProperties;

    /** Each leaderboard's rounds are read at most once a minute, however many players look. */
    private final Cache<Board, List<Standing>> standings =
        Caffeine.newBuilder().maximumSize(MAX_BOARDS).expireAfterWrite(FRESH_FOR).build();

    /** Not the cache's own lock: waiting for the database inside it would hold up every virtual thread. */
    private final ReentrantLock reading = new ReentrantLock();

    public StatsService(
        GameService gameService,
        StatsRepository statsRepository,
        CasinoProperties casinoProperties,
        ExchangeProperties exchangeProperties,
        LeaderboardProperties leaderboardProperties) {
        this.gameService = gameService;
        this.statsRepository = statsRepository;
        this.casinoProperties = casinoProperties;
        this.exchangeProperties = exchangeProperties;
        this.leaderboardProperties = leaderboardProperties;
    }

    PlayerStats getStats(String userId) {
        return new PlayerStats(statsRepository.findByPlayer(userId, casinoProperties.isAdmin(userId)));
    }

    /** This week's leaderboard of that game, or of every game when it is null. Only the general one goes by chips. */
    Leaderboard getLeaderboard(String userId, String game, String by, Instant now) {
        LeaderboardOrder order = LeaderboardOrder.of(by);

        if (game != null) {
            if (order != LeaderboardOrder.RATIO) {
                throw new ApiException(ErrorCode.INVALID_QUERY);
            }

            gameService.get(userId, game);
        }

        LeaderboardWeek week = LeaderboardWeek.at(now, exchangeProperties.timeZone());
        List<Standing> everyone = findStandings(new Board(game, week.startsAt()));

        return Leaderboard.of(everyone, order, leaderboardProperties.minRounds(), userId, week.resetsAt());
    }

    private List<Standing> findStandings(Board board) {
        List<Standing> known = standings.getIfPresent(board);

        if (known != null) {
            return known;
        }

        reading.lock();

        try {
            List<Standing> read = standings.getIfPresent(board);

            if (read == null) {
                read = statsRepository.findStandings(board.game(), board.since());
                standings.put(board, read);
            }

            return read;
        } finally {
            reading.unlock();
        }
    }

    /** The week is part of the key, so Monday starts empty instead of a minute late. */
    private record Board(
        String game,
        Instant since
    ) {
    }
}
