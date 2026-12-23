package com.necocasino.error;

import org.springframework.http.HttpStatus;

/** Every error the API answers with; the site owns the wording of each code. */
public enum ErrorCode {

    INVALID_BODY("invalid_body", HttpStatus.BAD_REQUEST),
    INVALID_QUERY("invalid_query", HttpStatus.BAD_REQUEST),
    NOT_AUTHENTICATED("not_authenticated", HttpStatus.UNAUTHORIZED),
    EXCLUDED("excluded", HttpStatus.FORBIDDEN),
    CSRF_INVALID("csrf_invalid", HttpStatus.FORBIDDEN),
    INSUFFICIENT_POINTS("insufficient_points", HttpStatus.CONFLICT),
    INSUFFICIENT_CHIPS("insufficient_chips", HttpStatus.CONFLICT),
    CASH_OUT_LIMIT_REACHED("cash_out_limit_reached", HttpStatus.CONFLICT),
    IDEMPOTENCY_KEY_REUSED("idempotency_key_reused", HttpStatus.CONFLICT),
    INVALID_AMOUNT("invalid_amount", HttpStatus.UNPROCESSABLE_CONTENT),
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
