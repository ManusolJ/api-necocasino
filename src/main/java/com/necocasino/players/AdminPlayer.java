package com.necocasino.players;

import com.necocasino.wallet.CasinoWallet;

import java.time.Instant;
import java.util.List;

/** One player's account as an admin sees it, with the last things admins did to it. */
public record AdminPlayer(
    String id,
    String displayName,
    String avatarUrl,
    boolean admin,
    boolean blocked,
    Instant createdAt,
    Instant lastLoginAt,
    Instant lastSeenAt,
    CasinoWallet wallet,
    List<AdminOpenRound> openRounds,
    List<AdminAction> actions
) {

    static AdminPlayer of(
        PlayerAccount account,
        boolean admin,
        CasinoWallet wallet,
        List<AdminOpenRound> openRounds,
        List<AdminAction> actions) {
        return new AdminPlayer(
            account.id(),
            account.displayName(),
            account.avatarUrl(),
            admin,
            account.blocked(),
            account.createdAt(),
            account.lastLoginAt(),
            account.lastSeenAt(),
            wallet,
            openRounds,
            actions);
    }
}
