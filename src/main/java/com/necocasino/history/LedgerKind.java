package com.necocasino.history;

/** Why a player's chips or points moved. */
public enum LedgerKind {

    BUY("buy"),
    CASH_OUT("cash_out"),
    DAILY_GIFT("daily_gift"),
    ADJUSTMENT("adjustment"),
    FARM_SALE("farm_sale"),
    FARM_VISIT("farm_visit"),
    FARM_BUILD("farm_build"),
    ROUND_CHARGE("round_charge"),
    ROUND_PRIZE("round_prize"),
    ROUND_REFUND("round_refund");

    private final String code;

    LedgerKind(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
