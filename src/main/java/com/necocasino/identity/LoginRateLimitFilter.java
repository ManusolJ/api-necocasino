package com.necocasino.identity;

import org.springframework.stereotype.Component;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import org.springframework.web.filter.OncePerRequestFilter;

import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.necocasino.config.CasinoProperties;
import com.necocasino.ratelimit.RateLimits;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;

/** Sends a visitor who starts too many logins back to the login page, before each one writes a session. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class LoginRateLimitFilter extends OncePerRequestFilter {

    private static final int NETWORK_BYTES = 8;
    private static final String VISITOR_IP = "CF-Connecting-IP";

    private final RequestMatcher startsLogin =
        PathPatternRequestMatcher.withDefaults().matcher("/oauth2/authorization/**");

    private final RateLimits rateLimits;
    private final CasinoProperties casinoProperties;

    public LoginRateLimitFilter(RateLimits rateLimits, CasinoProperties casinoProperties) {
        this.rateLimits = rateLimits;
        this.casinoProperties = casinoProperties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (startsLogin.matches(request) && !rateLimits.allowsLogin(visitor(request))) {
            response.sendRedirect(
                casinoProperties.frontendUrl() + "/auth?error=" + LoginError.RATE_LIMITED.code());
            return;
        }

        chain.doFilter(request, response);
    }

    /** Behind the tunnel every request comes from cloudflared; Cloudflare names the visitor in a header. */
    private String visitor(HttpServletRequest request) throws UnknownHostException {
        String header = request.getHeader(VISITOR_IP);
        String ip = header == null ? request.getRemoteAddr() : header;

        return ip.contains(":") ? networkOf(ip) : ip;
    }

    /** One IPv6 visitor holds a whole /64 and can change address at will, so they are known by those 8 bytes. */
    private String networkOf(String ipv6) throws UnknownHostException {
        return HexFormat.of().formatHex(InetAddress.getByName(ipv6).getAddress(), 0, NETWORK_BYTES);
    }
}
