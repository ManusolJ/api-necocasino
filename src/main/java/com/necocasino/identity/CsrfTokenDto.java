package com.necocasino.identity;

/** The token every write must send back, and the header to send it in. */
public record CsrfTokenDto(
    String headerName,
    String token
) {
}
