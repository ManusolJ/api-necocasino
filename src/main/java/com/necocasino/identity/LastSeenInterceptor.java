package com.necocasino.identity;

import org.springframework.stereotype.Component;

import org.springframework.dao.DataAccessException;

import org.springframework.web.servlet.HandlerInterceptor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.security.Principal;
import java.time.Duration;

/** Notes when each player uses the casino, once an hour at most. A request never waits for the row, nor fails because of it. */
@Component
public class LastSeenInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(LastSeenInterceptor.class);

    private static final int MAX_PLAYERS = 10_000;
    private static final Duration PRECISION = Duration.ofHours(1);

    private final PlayerRepository playerRepository;

    /** The players noted already. */
    private final Cache<String, Boolean> noted =
        Caffeine.newBuilder().maximumSize(MAX_PLAYERS).expireAfterWrite(PRECISION).build();

    public LastSeenInterceptor(PlayerRepository playerRepository) {
        this.playerRepository = playerRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Principal principal = request.getUserPrincipal();

        if (principal != null && noted.asMap().putIfAbsent(principal.getName(), true) == null) {
            note(principal.getName());
        }

        return true;
    }

    private void note(String userId) {
        boolean saved = false;

        try {
            saved = playerRepository.saveLastSeen(userId);
        } catch (DataAccessException ex) {
            log.warn("Could not note that a player was here; their next request tries again", ex);
        }

        if (!saved) {
            noted.invalidate(userId);
        }
    }
}
