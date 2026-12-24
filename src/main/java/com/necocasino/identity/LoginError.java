package com.necocasino.identity;

/** Why a login failed, as the site reads it from `/auth?error=`. */
enum LoginError {

    NOT_MEMBER("not_member"),
    BLOCKED("blocked"),
    STATE_MISMATCH("state_mismatch"),
    RATE_LIMITED("rate_limited"),
    DISCORD_UNAVAILABLE("discord_unavailable");

    private final String code;

    LoginError(String code) {
        this.code = code;
    }

    String code() {
        return code;
    }
}
