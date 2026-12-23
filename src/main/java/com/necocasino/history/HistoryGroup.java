package com.necocasino.history;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.util.List;

/** The tabs of the history: everything, exchanges only, or rounds only. */
enum HistoryGroup {

    ALL(List.of(LedgerKind.values())),
    EXCHANGES(List.of(LedgerKind.BUY, LedgerKind.CASH_OUT)),
    ROUNDS(List.of(LedgerKind.ROUND_CHARGE, LedgerKind.ROUND_PRIZE, LedgerKind.ROUND_REFUND));

    private final List<LedgerKind> kinds;

    HistoryGroup(List<LedgerKind> kinds) {
        this.kinds = kinds;
    }

    /** The group named by the `group` query parameter; absent means everything. */
    static HistoryGroup of(String parameter) {
        return switch (parameter) {
            case null -> ALL;
            case "exchanges" -> EXCHANGES;
            case "rounds" -> ROUNDS;
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    List<LedgerKind> kinds() {
        return kinds;
    }
}
