package com.necocasino.error;

import org.springframework.stereotype.Component;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import org.springframework.web.filter.OncePerRequestFilter;

import org.springframework.transaction.TransactionException;

import org.springframework.dao.DataAccessResourceFailureException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/** Answers 503 when the session, read from the database before any controller runs, can't be loaded. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseDownFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(DatabaseDownFilter.class);

    private final ErrorWriter errorWriter;

    public DatabaseDownFilter(ErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (TransactionException | DataAccessResourceFailureException ex) {
            if (response.isCommitted()) {
                throw ex;
            }

            log.error("The database is unreachable", ex);
            response.resetBuffer();
            errorWriter.write(response, ErrorCode.UNAVAILABLE);
        }
    }
}
