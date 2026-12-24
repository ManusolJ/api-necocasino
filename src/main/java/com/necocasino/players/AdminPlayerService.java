package com.necocasino.players;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.necocasino.config.CasinoProperties;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;
import com.necocasino.idempotency.IdempotencyService;
import com.necocasino.wallet.AdjustmentService;
import com.necocasino.wallet.ChipRepository;
import com.necocasino.wallet.WalletService;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** What admins see and change of the players' accounts. Every change is recorded with who made it and why. */
@Service
public class AdminPlayerService {

    private final Clock clock;
    private final WalletService walletService;
    private final ChipRepository chipRepository;
    private final CasinoProperties casinoProperties;
    private final AdjustmentService adjustmentService;
    private final IdempotencyService idempotencyService;
    private final AdminPlayerRepository adminPlayerRepository;

    public AdminPlayerService(
        Clock clock,
        WalletService walletService,
        ChipRepository chipRepository,
        CasinoProperties casinoProperties,
        AdjustmentService adjustmentService,
        IdempotencyService idempotencyService,
        AdminPlayerRepository adminPlayerRepository) {
        this.clock = clock;
        this.walletService = walletService;
        this.chipRepository = chipRepository;
        this.casinoProperties = casinoProperties;
        this.adjustmentService = adjustmentService;
        this.idempotencyService = idempotencyService;
        this.adminPlayerRepository = adminPlayerRepository;
    }

    AdminPlayerList list(PlayerQuery query) {
        return query.apply(adminPlayerRepository.findAll());
    }

    /** Read from one snapshot, so the balances and the actions agree. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    AdminPlayer get(String userId) {
        return read(userId, now());
    }

    /** Gives chips and points, or takes them when negative. */
    @Transactional
    AdminPlayer adjust(String adminId, String userId, UUID key, long chipsDelta, long pointsDelta, String reason) {
        String request = "adjust:" + adminId + ":" + chipsDelta + ":" + pointsDelta + ":" + reason;

        find(userId);
        chipRepository.lock(userId);

        return idempotencyService.once(userId, key, request, AdminPlayer.class, () -> {
            Instant now = now();

            adjustmentService.adjust(userId, chipsDelta, pointsDelta, now);
            adminPlayerRepository.recordAction(
                adminId,
                userId,
                AdminActionKind.ADJUSTMENT,
                (int) chipsDelta,
                (int) pointsDelta,
                reason,
                now);

            return read(userId, now);
        });
    }

    /** Logs the player out and keeps them out. Blocking them again ends the sessions there are, and nothing else. */
    @Transactional
    AdminPlayer block(String adminId, String userId, String reason) {
        find(userId);

        if (casinoProperties.isAdmin(userId)) {
            throw new ApiException(ErrorCode.PLAYER_IS_ADMIN);
        }

        Instant now = now();

        if (adminPlayerRepository.block(userId, now)) {
            adminPlayerRepository.recordAction(adminId, userId, AdminActionKind.BLOCK, 0, 0, reason, now);
        }

        adminPlayerRepository.endSessions(userId);

        return read(userId, now);
    }

    /** Lets the player in again. */
    @Transactional
    AdminPlayer unblock(String adminId, String userId, String reason) {
        find(userId);

        Instant now = now();

        if (adminPlayerRepository.unblock(userId)) {
            adminPlayerRepository.recordAction(adminId, userId, AdminActionKind.UNBLOCK, 0, 0, reason, now);
        }

        return read(userId, now);
    }

    private AdminPlayer read(String userId, Instant now) {
        return AdminPlayer.of(
            find(userId),
            casinoProperties.isAdmin(userId),
            walletService.getWallet(userId, now),
            adminPlayerRepository.findOpenRounds(userId),
            adminPlayerRepository.findActions(userId));
    }

    private PlayerAccount find(String userId) {
        return adminPlayerRepository
            .find(userId)
            .orElseThrow(() -> new ApiException(ErrorCode.PLAYER_NOT_FOUND));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
