package com.necocasino.rounds;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.error.ErrorDto;
import com.necocasino.ratelimit.RateLimits;
import com.necocasino.tables.TableService;

import java.security.Principal;
import java.util.UUID;

/** Playing: open a round, move in it, or find the one left open. */
@RestController
@RequestMapping(path = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class RoundController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final RateLimits rateLimits;
    private final RoundSweep roundSweep;
    private final RoundService roundService;

    public RoundController(RateLimits rateLimits, RoundSweep roundSweep, RoundService roundService) {
        this.rateLimits = rateLimits;
        this.roundSweep = roundSweep;
        this.roundService = roundService;
    }

    /** The round to go on with when the game's screen loads. */
    @GetMapping("/games/{kind}/rounds/open")
    public ResponseEntity<OpenRound> openRound(Principal principal, @PathVariable String kind) {
        roundSweep.settleExpired(principal.getName());

        return ResponseEntity.ok(roundService.findOpen(principal.getName(), kind));
    }

    /** Pays the entry and starts a round. */
    @PostMapping("/games/{kind}/rounds")
    public ResponseEntity<RoundResponse> open(
        Principal principal,
        @PathVariable String kind,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid OpenRequest request) {
        String userId = principal.getName();
        rateLimits.checkRound(userId);
        roundSweep.settleExpired(userId);

        return ResponseEntity.ok(roundService.open(userId, key, kind, request.entryChips(), request.input()));
    }

    /** Makes a move in an open round. */
    @PostMapping("/rounds/{id}/actions")
    public ResponseEntity<RoundResponse> act(
        Principal principal,
        @PathVariable int id,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid ActionRequest request) {
        String userId = principal.getName();

        if (request.action().equals(TableService.WAIT)) {
            return ResponseEntity.ok(wait(userId, id, request));
        }

        rateLimits.checkRound(userId);
        roundSweep.settleExpired(userId);

        return ResponseEntity.ok(
            roundService.act(userId, key, id, request.seq(), request.action(), request.input()));
    }

    /** Players at a table ask all the time, and most times nothing has happened. */
    private RoundResponse wait(String userId, int id, ActionRequest request) {
        rateLimits.checkWait(userId);
        roundSweep.settleExpired(userId);

        if (!request.input().isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_INPUT);
        }

        return roundService.glance(userId, id).orElseGet(() -> roundService.catchUp(userId, id));
    }

    @ExceptionHandler
    public ResponseEntity<RoundConflict> conflict(RoundConflictException ex) {
        return ResponseEntity
            .status(ex.errorCode().status())
            .body(new RoundConflict(ErrorDto.of(ex.errorCode()).error(), ex.round()));
    }
}
