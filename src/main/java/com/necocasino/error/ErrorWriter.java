package com.necocasino.error;

import org.springframework.stereotype.Component;

import org.springframework.http.MediaType;

import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/** Writes the error body from a filter, where no controller advice applies. */
@Component
public class ErrorWriter {

    private final JsonMapper jsonMapper;

    public ErrorWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getOutputStream().write(jsonMapper.writeValueAsBytes(ErrorDto.of(errorCode)));
    }
}
