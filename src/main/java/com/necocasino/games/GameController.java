package com.necocasino.games;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.security.Principal;

/** The catalogue of games. */
@RestController
@RequestMapping(path = "/api/games", produces = MediaType.APPLICATION_JSON_VALUE)
public class GameController {

    private final GameService gameService;

    public GameController(GameService gameService) {
        this.gameService = gameService;
    }

    /** The games that match every parameter sent. */
    @GetMapping
    public ResponseEntity<GameList> games(
        Principal principal,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) String mode,
        @RequestParam(required = false) String players,
        @RequestParam(required = false) String favorites,
        @RequestParam(required = false) String featured,
        @RequestParam(required = false) String sort,
        @RequestParam(required = false) @Min(1) @Max(50) Integer limit) {
        GameQuery query = new GameQuery(q, mode, players, favorites, featured, sort, limit);

        return ResponseEntity.ok(gameService.list(principal.getName(), query));
    }

    /** One game, with its limits and odds. */
    @GetMapping("/{kind}")
    public ResponseEntity<CasinoGameDetail> game(Principal principal, @PathVariable String kind) {
        Game game = gameService.get(principal.getName(), kind);

        return ResponseEntity.ok(CasinoGameDetail.of(game, gameService.rulesOf(kind)));
    }

    /** Marks the game as one of the player's favourites. */
    @PutMapping("/{kind}/like")
    public ResponseEntity<GameLike> like(Principal principal, @PathVariable String kind) {
        return ResponseEntity.ok(gameService.like(principal.getName(), kind));
    }

    /** Takes the game out of the player's favourites. */
    @DeleteMapping("/{kind}/like")
    public ResponseEntity<GameLike> unlike(Principal principal, @PathVariable String kind) {
        return ResponseEntity.ok(gameService.unlike(principal.getName(), kind));
    }
}
