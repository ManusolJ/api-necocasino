package com.necocasino.games;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import java.security.Principal;

/** The catalogue as the admin panel edits it. `SecurityConfig` lets only admins in. */
@RestController
@RequestMapping(path = "/api/admin/games", produces = MediaType.APPLICATION_JSON_VALUE)
public class AdminGameController {

    private final AdminGameService adminGameService;

    public AdminGameController(AdminGameService adminGameService) {
        this.adminGameService = adminGameService;
    }

    /** Every game, hidden ones included, and the ones waiting to be added. */
    @GetMapping
    public ResponseEntity<AdminGameList> games(Principal principal) {
        return ResponseEntity.ok(adminGameService.list(principal.getName()));
    }

    /** Adds the game, or replaces what the catalogue says about it. */
    @PutMapping("/{kind}")
    public ResponseEntity<AdminGame> save(
        Principal principal, @PathVariable String kind, @RequestBody @Valid SaveGameRequest request) {
        return ResponseEntity.ok(adminGameService.save(principal.getName(), kind, request));
    }
}
