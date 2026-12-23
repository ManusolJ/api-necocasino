package com.necocasino.error;

/** The body of every error response. */
public record ErrorDto(
    Detail error
) {

    public static ErrorDto of(ErrorCode errorCode) {
        return new ErrorDto(new Detail(errorCode.code()));
    }

    /** What went wrong, as a code. */
    public record Detail(
        String code
    ) {
    }
}
