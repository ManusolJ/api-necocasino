package com.necocasino.idempotency;

/** What a key was first used for, and the JSON it was answered with. */
record StoredResponse(
    String request,
    String response
) {
}
