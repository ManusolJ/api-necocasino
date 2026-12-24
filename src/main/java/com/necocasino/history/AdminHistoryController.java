package com.necocasino.history;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.identity.PlayerRepository;

/** Any player's chip movements. `SecurityConfig` lets only admins in. */
@RestController
@RequestMapping("/api/admin/players/{id}/history")
public class AdminHistoryController {

    private final HistoryService historyService;
    private final PlayerRepository playerRepository;

    public AdminHistoryController(HistoryService historyService, PlayerRepository playerRepository) {
        this.historyService = historyService;
        this.playerRepository = playerRepository;
    }

    /** One page, as the player sees it. */
    @GetMapping
    public ResponseEntity<HistoryPage> history(
        @PathVariable String id,
        @RequestParam(defaultValue = "" + Integer.MAX_VALUE) @Min(1) int before,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
        @RequestParam(required = false) String group) {
        if (playerRepository.findProfile(id).isEmpty()) {
            throw new ApiException(ErrorCode.PLAYER_NOT_FOUND);
        }

        return ResponseEntity.ok(historyService.getPage(id, before, limit, group));
    }
}
