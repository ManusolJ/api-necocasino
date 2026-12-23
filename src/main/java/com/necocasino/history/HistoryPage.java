package com.necocasino.history;

import java.util.List;

/** Movements, newest first; nextBefore is null when there is no older page. */
public record HistoryPage(
    List<CasinoLedgerEntry> entries,
    Integer nextBefore
) {

    /** Builds the page from one row more than it holds, which tells whether an older page exists. */
    static HistoryPage of(List<CasinoLedgerEntry> rows, int limit) {
        if (rows.size() <= limit) {
            return new HistoryPage(rows, null);
        }

        return new HistoryPage(List.copyOf(rows.subList(0, limit)), rows.get(limit - 1).id());
    }
}
