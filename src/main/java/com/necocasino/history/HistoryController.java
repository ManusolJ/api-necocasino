package com.necocasino.history;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.security.Principal;

/** The player's chip movements. */
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final LedgerRepository ledgerRepository;

    public HistoryController(LedgerRepository ledgerRepository) {
        this.ledgerRepository = ledgerRepository;
    }

    /** One page, newest first; `before` is the previous page's `nextBefore`. */
    @GetMapping
    public ResponseEntity<HistoryPage> history(
        Principal principal,
        @RequestParam(defaultValue = "" + Integer.MAX_VALUE) @Min(1) int before,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
        @RequestParam(required = false) String group) {
        HistoryGroup historyGroup = HistoryGroup.of(group);

        return ResponseEntity.ok(HistoryPage.of(
            ledgerRepository.findPage(principal.getName(), before, historyGroup, limit + 1),
            limit));
    }
}
