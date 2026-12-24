package com.necocasino.players;

/** The things an admin can do to a player's account. */
enum AdminActionKind {

    ADJUSTMENT("adjustment"),
    BLOCK("block"),
    UNBLOCK("unblock");

    private final String code;

    AdminActionKind(String code) {
        this.code = code;
    }

    String code() {
        return code;
    }
}
