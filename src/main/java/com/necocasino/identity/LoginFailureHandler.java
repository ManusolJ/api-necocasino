package com.necocasino.identity;

import org.springframework.stereotype.Component;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.necocasino.config.CasinoProperties;

import java.io.IOException;

/** Sends a failed login back to the site's login page with the reason, or without one when the user cancelled. */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

    private final CasinoProperties casinoProperties;

    public LoginFailureHandler(CasinoProperties casinoProperties) {
        this.casinoProperties = casinoProperties;
    }

    @Override
    public void onAuthenticationFailure(
        HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
        throws IOException {
        String loginPage = casinoProperties.frontendUrl() + "/auth";
        String errorCode = errorCode(exception);

        if (OAuth2ErrorCodes.ACCESS_DENIED.equals(errorCode)) {
            response.sendRedirect(loginPage);
            return;
        }

        LoginError error = toLoginError(errorCode);

        if (error == LoginError.DISCORD_UNAVAILABLE) {
            log.warn("Discord login failed: {}", errorCode, exception);
        }

        response.sendRedirect(loginPage + "?error=" + error.code());
    }

    private String errorCode(AuthenticationException exception) {
        return exception instanceof OAuth2AuthenticationException oauth2 ? oauth2.getError().getErrorCode() : "";
    }

    private LoginError toLoginError(String errorCode) {
        return switch (errorCode) {
            case "not_member" -> LoginError.NOT_MEMBER;
            case "blocked" -> LoginError.BLOCKED;
            case "authorization_request_not_found", "invalid_state_parameter", OAuth2ErrorCodes.INVALID_REQUEST ->
                LoginError.STATE_MISMATCH;
            default -> LoginError.DISCORD_UNAVAILABLE;
        };
    }
}
