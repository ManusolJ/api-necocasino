package com.necocasino.error;

import org.springframework.stereotype.Component;

import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.webmvc.error.DefaultErrorAttributes;

import org.springframework.web.context.request.WebRequest;

import java.util.Map;

/** Gives the errors nobody handles, such as an unknown path or a bug, the same body as the rest. */
@Component
public class CodedErrorAttributes extends DefaultErrorAttributes {

    @Override
    public Map<String, Object> getErrorAttributes(WebRequest request, ErrorAttributeOptions options) {
        return Map.of("error", ErrorDto.of(ErrorCode.UNEXPECTED).error());
    }
}
