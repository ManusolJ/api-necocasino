package com.necocasino.identity;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.security.web.csrf.CsrfToken;

import com.necocasino.config.CasinoProperties;
import com.necocasino.error.ApiException;
import com.necocasino.error.ErrorCode;

import java.security.Principal;

/** Who is logged in, and the token their writes need. */
@RestController
@RequestMapping("/api")
public class IdentityController {

    private final GuildService guildService;
    private final PlayerRepository playerRepository;
    private final CasinoProperties casinoProperties;

    public IdentityController(
        GuildService guildService, PlayerRepository playerRepository, CasinoProperties casinoProperties) {
        this.guildService = guildService;
        this.playerRepository = playerRepository;
        this.casinoProperties = casinoProperties;
    }

    /** The logged-in player and their guild. */
    @GetMapping("/me")
    public ResponseEntity<CasinoMe> me(Principal principal) {
        Player player = playerRepository
            .findProfile(principal.getName())
            .orElseThrow(() -> new ApiException(ErrorCode.NOT_AUTHENTICATED));

        boolean admin = casinoProperties.isAdmin(player.userId());

        return ResponseEntity.ok(CasinoMe.of(player, guildService.getGuild(), admin));
    }

    /** The session's CSRF token, masked anew on every read. */
    @GetMapping("/csrf")
    public ResponseEntity<CsrfTokenDto> csrf(CsrfToken token) {
        return ResponseEntity.ok(new CsrfTokenDto(token.getHeaderName(), token.getToken()));
    }
}
