package com.necocasino.wallet;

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
import java.time.Clock;
import java.util.UUID;

/** The player's balances, the exchange between points and chips, and the daily gift. */
@RestController
@RequestMapping(path = "/api/wallet", produces = MediaType.APPLICATION_JSON_VALUE)
public class WalletController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final Clock clock;
    private final RateLimits rateLimits;
    private final WalletService walletService;
    private final ExchangeService exchangeService;
    private final DailyGiftService dailyGiftService;

    public WalletController(
        Clock clock,
        RateLimits rateLimits,
        WalletService walletService,
        ExchangeService exchangeService,
        DailyGiftService dailyGiftService) {
        this.clock = clock;
        this.rateLimits = rateLimits;
        this.walletService = walletService;
        this.exchangeService = exchangeService;
        this.dailyGiftService = dailyGiftService;
    }

    /** The balances, the rates, today's cash-out window and today's gift. */
    @GetMapping
    public ResponseEntity<CasinoWallet> wallet(Principal principal) {
        return ResponseEntity.ok(walletService.getWallet(principal.getName(), clock.instant()));
    }

    /** Spends points on chips. */
    @PostMapping("/buy")
    public ResponseEntity<ExchangeResponse> buy(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid ExchangeRequest request) {
        rateLimits.checkExchange(principal.getName());

        return ResponseEntity.ok(exchangeService.buy(principal.getName(), key, request.points()));
    }

    /** Turns chips back into the points asked for. */
    @PostMapping("/cash-out")
    public ResponseEntity<ExchangeResponse> cashOut(
        Principal principal,
        @RequestHeader(IDEMPOTENCY_KEY) UUID key,
        @RequestBody @Valid ExchangeRequest request) {
        rateLimits.checkExchange(principal.getName());

        return ResponseEntity.ok(exchangeService.cashOut(principal.getName(), key, request.points()));
    }

    /** Gives today's free chips to a player who is running out of them. */
    @PostMapping("/daily-gift")
    public ResponseEntity<ExchangeResponse> dailyGift(Principal principal, @RequestHeader(IDEMPOTENCY_KEY) UUID key) {
        rateLimits.checkExchange(principal.getName());

        return ResponseEntity.ok(dailyGiftService.claim(principal.getName(), key));
    }
}
