package com.necocasino.games;

import org.springframework.stereotype.Service;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The catalogue, and the rules behind each of its games. */
@Service
public class GameService {

    private final GameRepository gameRepository;
    private final Map<String, GameRules> rulesByKind;

    public GameService(GameRepository gameRepository, List<GameRules> rules) {
        this.gameRepository = gameRepository;
        this.rulesByKind = rules.stream().collect(Collectors.toMap(GameRules::kind, Function.identity()));
    }

    /** The game as that player sees it. */
    public Game get(String userId, String kind) {
        return gameRepository.find(userId, kind).orElseThrow(() -> new ApiException(ErrorCode.GAME_NOT_FOUND));
    }

    public GameRules rulesOf(String kind) {
        GameRules rules = rulesByKind.get(kind);

        if (rules == null) {
            throw new IllegalStateException("No rules for the game " + kind);
        }

        return rules;
    }

    /** Likes the game; liking it again changes nothing. */
    GameLike like(String userId, String kind) {
        get(userId, kind);
        gameRepository.like(userId, kind);

        return GameLike.of(get(userId, kind));
    }

    /** Takes the like back; without one, it changes nothing. */
    GameLike unlike(String userId, String kind) {
        get(userId, kind);
        gameRepository.unlike(userId, kind);

        return GameLike.of(get(userId, kind));
    }

    GameList list(String userId, GameQuery query) {
        List<CasinoGameSummary> games = gameRepository.findAll(userId).stream().map(Game::summary).toList();

        return new GameList(query.apply(games));
    }
}
