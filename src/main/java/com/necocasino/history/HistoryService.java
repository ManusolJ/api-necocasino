package com.necocasino.history;

import org.springframework.stereotype.Service;

/** Pages through a player's chip movements. */
@Service
public class HistoryService {

    private final LedgerRepository ledgerRepository;

    public HistoryService(LedgerRepository ledgerRepository) {
        this.ledgerRepository = ledgerRepository;
    }

    HistoryPage getPage(String userId, int before, int limit, String group) {
        HistoryGroup historyGroup = HistoryGroup.of(group);

        return HistoryPage.of(ledgerRepository.findPage(userId, before, historyGroup, limit + 1), limit);
    }
}
