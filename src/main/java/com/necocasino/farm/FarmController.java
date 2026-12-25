package com.necocasino.farm;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import com.necocasino.ratelimit.RateLimits;

import java.security.Principal;
import java.util.UUID;

/** Working the player's farm. */
@RestController
@RequestMapping(path = "/api/farm", produces = MediaType.APPLICATION_JSON_VALUE)
public class FarmController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final RateLimits rateLimits;
    private final FarmService farmService;

    public FarmController(RateLimits rateLimits, FarmService farmService) {
        this.rateLimits = rateLimits;
        this.farmService = farmService;
    }

    @GetMapping
    public ResponseEntity<CasinoFarm> farm(Principal principal) {
        return ResponseEntity.ok(farmService.getFarm(principal.getName()));
    }

    /** Clocks in for the day. */
    @PostMapping("/visit")
    public ResponseEntity<FarmResponse> visit(Principal principal, @RequestHeader(IDEMPOTENCY_KEY) UUID key) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.visit(principal.getName(), key));
    }

    @PostMapping("/plant")
    public ResponseEntity<FarmResponse> plant(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid PlantRequest request) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.plant(principal.getName(), key, request.crop(), request.plots()));
    }

    @PostMapping("/harvest")
    public ResponseEntity<FarmResponse> harvest(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid HarvestRequest request) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.harvest(principal.getName(), key, request.plots()));
    }

    /** Turns ingredients into something better. */
    @PostMapping("/mix")
    public ResponseEntity<FarmResponse> mix(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid ItemRequest request) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.mix(principal.getName(), key, request.item(), request.amount()));
    }

    /** Turns what is in the fridge into chips. */
    @PostMapping("/sell")
    public ResponseEntity<FarmResponse> sell(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid ItemRequest request) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.sell(principal.getName(), key, request.item(), request.amount()));
    }

    /** Orders the next plot. */
    @PostMapping("/build")
    public ResponseEntity<FarmResponse> build(Principal principal, @RequestHeader(IDEMPOTENCY_KEY) UUID key) {
        rateLimits.checkFarm(principal.getName());

        return ResponseEntity.ok(farmService.build(principal.getName(), key));
    }
}
