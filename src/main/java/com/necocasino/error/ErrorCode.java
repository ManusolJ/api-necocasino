package com.necocasino.error;

import org.springframework.http.HttpStatus;

/** Every error the API answers with; the site owns the wording of each code. */
public enum ErrorCode {

    INVALID_BODY("invalid_body", HttpStatus.BAD_REQUEST),
    INVALID_QUERY("invalid_query", HttpStatus.BAD_REQUEST),
    NOT_AUTHENTICATED("not_authenticated", HttpStatus.UNAUTHORIZED),
    EXCLUDED("excluded", HttpStatus.FORBIDDEN),
    CSRF_INVALID("csrf_invalid", HttpStatus.FORBIDDEN),
    NOT_ADMIN("not_admin", HttpStatus.FORBIDDEN),
    GAME_NOT_FOUND("game_not_found", HttpStatus.NOT_FOUND),
    ROUND_NOT_FOUND("round_not_found", HttpStatus.NOT_FOUND),
    ROOM_NOT_FOUND("room_not_found", HttpStatus.NOT_FOUND),
    PLAYER_NOT_FOUND("player_not_found", HttpStatus.NOT_FOUND),
    ROOM_FULL("room_full", HttpStatus.CONFLICT),
    INSUFFICIENT_POINTS("insufficient_points", HttpStatus.CONFLICT),
    INSUFFICIENT_CHIPS("insufficient_chips", HttpStatus.CONFLICT),
    CASH_OUT_LIMIT_REACHED("cash_out_limit_reached", HttpStatus.CONFLICT),
    NO_BOT_ACCOUNT("no_bot_account", HttpStatus.CONFLICT),
    TOO_MANY_CHIPS("too_many_chips", HttpStatus.CONFLICT),
    DAILY_GIFT_CLAIMED("daily_gift_claimed", HttpStatus.CONFLICT),
    FARM_ALREADY_VISITED("farm_already_visited", HttpStatus.CONFLICT),
    FARM_LIMIT_REACHED("farm_limit_reached", HttpStatus.CONFLICT),
    FARM_FULL("farm_full", HttpStatus.CONFLICT),
    ALREADY_BUILDING("already_building", HttpStatus.CONFLICT),
    CROP_LOCKED("crop_locked", HttpStatus.CONFLICT),
    CROP_NOT_READY("crop_not_ready", HttpStatus.CONFLICT),
    PLOT_NOT_EMPTY("plot_not_empty", HttpStatus.CONFLICT),
    NOT_ENOUGH_ITEMS("not_enough_items", HttpStatus.CONFLICT),
    IDEMPOTENCY_KEY_REUSED("idempotency_key_reused", HttpStatus.CONFLICT),
    ROUND_ALREADY_OPEN("round_already_open", HttpStatus.CONFLICT),
    ROUND_OUT_OF_SYNC("round_out_of_sync", HttpStatus.CONFLICT),
    ROUND_SETTLED("round_settled", HttpStatus.CONFLICT),
    PLAYER_IS_ADMIN("player_is_admin", HttpStatus.CONFLICT),
    ENTRY_OUT_OF_RANGE("entry_out_of_range", HttpStatus.UNPROCESSABLE_CONTENT),
    ACTION_NOT_ALLOWED("action_not_allowed", HttpStatus.UNPROCESSABLE_CONTENT),
    INVALID_INPUT("invalid_input", HttpStatus.UNPROCESSABLE_CONTENT),
    INVALID_AMOUNT("invalid_amount", HttpStatus.UNPROCESSABLE_CONTENT),
    RATE_LIMITED("rate_limited", HttpStatus.TOO_MANY_REQUESTS),
    UNEXPECTED("unexpected", HttpStatus.INTERNAL_SERVER_ERROR),
    UNAVAILABLE("unavailable", HttpStatus.SERVICE_UNAVAILABLE);

    private final String code;
    private final HttpStatus status;

    ErrorCode(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
