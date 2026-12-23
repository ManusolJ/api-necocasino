package com.necocasino.config;

import org.springframework.core.MethodParameter;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;

import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

/**
 * Refuses a JSON body far larger than any the site sends before it is parsed: neither Tomcat nor Jackson limits it. Forms
 * never get here, so `application.yaml` caps those.
 */
@RestControllerAdvice
public class BodySizeCap extends RequestBodyAdviceAdapter {

    private static final int MAX_BYTES = 16 * 1024;

    @Override
    public boolean supports(
        MethodParameter parameter, Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(
        HttpInputMessage message,
        MethodParameter parameter,
        Type targetType,
        Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        byte[] body = message.getBody().readNBytes(MAX_BYTES + 1);

        if (body.length > MAX_BYTES) {
            throw new ApiException(ErrorCode.INVALID_BODY);
        }

        return new ReadBody(message.getHeaders(), new ByteArrayInputStream(body));
    }

    /** The message once its body is in memory. */
    private record ReadBody(
        HttpHeaders getHeaders,
        InputStream getBody
    ) implements HttpInputMessage {
    }
}
