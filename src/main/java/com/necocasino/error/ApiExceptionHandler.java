package com.necocasino.error;

import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import org.springframework.web.client.RestClientException;

import org.springframework.transaction.TransactionException;

import org.springframework.dao.DataAccessResourceFailureException;

import org.springframework.jdbc.UncategorizedSQLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;

/** Turns what a controller throws into the error body the site reads. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Postgres's lock_not_available. */
    private static final String LOCK_TIMEOUT = "55P03";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorDto> refused(ApiException ex) {
        return toResponse(ex.errorCode());
    }

    @ExceptionHandler({
            RestClientException.class, TransactionException.class, DataAccessResourceFailureException.class})
    public ResponseEntity<ErrorDto> unavailable(Exception ex) {
        log.error("A service the API depends on failed", ex);

        return toResponse(ErrorCode.UNAVAILABLE);
    }

    /** Someone else held a row for longer than `lock_timeout`, which Spring has no exception for. */
    @ExceptionHandler(UncategorizedSQLException.class)
    public ResponseEntity<ErrorDto> locked(UncategorizedSQLException ex) {
        if (!LOCK_TIMEOUT.equals(ex.getSQLException().getSQLState())) {
            throw ex;
        }

        return unavailable(ex);
    }

    /** A malformed read is a bad query; a malformed write is a bad body, its headers included. */
    @ExceptionHandler({
            HttpMessageNotReadableException.class, ServletRequestBindingException.class,
            MethodArgumentNotValidException.class, HandlerMethodValidationException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorDto> malformed(HttpServletRequest request) {
        boolean read = HttpMethod.GET.matches(request.getMethod());

        return toResponse(read ? ErrorCode.INVALID_QUERY : ErrorCode.INVALID_BODY);
    }

    private ResponseEntity<ErrorDto> toResponse(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.status()).body(ErrorDto.of(errorCode));
    }
}
