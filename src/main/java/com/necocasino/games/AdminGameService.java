package com.necocasino.games;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** What the casino says about its games. A game needs its rules first: a row alone couldn't be played. */
@Service
public class AdminGameService {

    private static final Logger log = LoggerFactory.getLogger(AdminGameService.class);

    private final GameRepository gameRepository;
    private final Set<String> playableKinds;

    public AdminGameService(GameRepository gameRepository, List<GameRules> rules) {
        this.gameRepository = gameRepository;
        this.playableKinds = rules.stream().map(GameRules::kind).collect(Collectors.toUnmodifiableSet());
    }

    AdminGameList list(String adminId) {
        List<AdminGame> games = gameRepository
            .findAll(adminId)
            .stream()
            .map(AdminGame::of)
            .sorted(Comparator.comparing(AdminGame::addedAt).reversed())
            .toList();

        Set<String> missing = new TreeSet<>(playableKinds);
        games.forEach(game -> missing.remove(game.kind()));

        return new AdminGameList(games, List.copyOf(missing));
    }

    /** Adds the game to the catalogue, or changes what it says. */
    @Transactional
    AdminGame save(String adminId, String kind, SaveGameRequest request) {
        if (!playableKinds.contains(kind)) {
            throw new ApiException(ErrorCode.GAME_NOT_FOUND);
        }

        gameRepository.save(kind, request);
        log.info("Admin {} saved the game {}: {}", adminId, kind, request);

        return gameRepository.find(adminId, kind).map(AdminGame::of).orElseThrow();
    }
}
