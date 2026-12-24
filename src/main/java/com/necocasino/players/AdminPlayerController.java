package com.necocasino.players;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.security.Principal;
import java.util.UUID;

/** The players as an admin manages them. `SecurityConfig` lets only admins in. */
@RestController
@RequestMapping(path = "/api/admin/players", produces = MediaType.APPLICATION_JSON_VALUE)
public class AdminPlayerController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final AdminPlayerService adminPlayerService;

    public AdminPlayerController(AdminPlayerService adminPlayerService) {
        this.adminPlayerService = adminPlayerService;
    }

    /** The players that match, by name or by their whole id. */
    @GetMapping
    public ResponseEntity<AdminPlayerList> players(
        @RequestParam(required = false) String q,
        @RequestParam(required = false) String sort,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit) {
        return ResponseEntity.ok(adminPlayerService.list(new PlayerQuery(q, sort, limit)));
    }

    /** One player's account. */
    @GetMapping("/{id}")
    public ResponseEntity<AdminPlayer> player(@PathVariable String id) {
        return ResponseEntity.ok(adminPlayerService.get(id));
    }

    /** Gives the player chips and points, or takes them. */
    @PostMapping("/{id}/adjustments")
    public ResponseEntity<AdminPlayer> adjust(
        Principal principal,
        @PathVariable String id,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid AdjustmentRequest request) {
        return ResponseEntity.ok(
            adminPlayerService.adjust(
                principal.getName(),
                id,
                key,
                request.chipsDelta(),
                request.pointsDelta(),
                request.reason()));
    }

    /** Logs the player out and keeps them out. */
    @PutMapping("/{id}/block")
    public ResponseEntity<AdminPlayer> block(
        Principal principal, @PathVariable String id, @RequestBody @Valid ReasonRequest request) {
        return ResponseEntity.ok(adminPlayerService.block(principal.getName(), id, request.reason()));
    }

    /** Lets the player in again. */
    @DeleteMapping("/{id}/block")
    public ResponseEntity<AdminPlayer> unblock(
        Principal principal, @PathVariable String id, @RequestBody @Valid ReasonRequest request) {
        return ResponseEntity.ok(adminPlayerService.unblock(principal.getName(), id, request.reason()));
    }
}
