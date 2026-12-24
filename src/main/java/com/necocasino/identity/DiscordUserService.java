package com.necocasino.identity;

import org.springframework.stereotype.Service;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Turns a Discord login into a player. Membership and blocks are checked here, before Spring Security authenticates the
 * session, so a user outside the guild or a blocked one never holds one. The principal keeps only the Discord id.
 */
@Service
public class DiscordUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private static final String ID_ATTRIBUTE = "id";

    private final RestClient restClient;
    private final DiscordClient discordClient;
    private final PlayerRepository playerRepository;

    public DiscordUserService(
        RestClient.Builder builder, DiscordClient discordClient, PlayerRepository playerRepository) {
        this.restClient = builder.build();
        this.discordClient = discordClient;
        this.playerRepository = playerRepository;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        String userId;

        try {
            userId = getUserId(request);

            if (playerRepository.isBlocked(userId)) {
                throw loginFailure(LoginError.BLOCKED);
            }

            playerRepository.saveProfile(Player.from(getMember(userId)));
        } catch (RestClientException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error(LoginError.DISCORD_UNAVAILABLE.code()), ex);
        }

        Map<String, Object> attributes = Map.of(ID_ATTRIBUTE, userId);

        return new DefaultOAuth2User(List.of(new OAuth2UserAuthority(attributes)), attributes, ID_ATTRIBUTE);
    }

    /** Who the access token belongs to. */
    private String getUserId(OAuth2UserRequest request) {
        DiscordMember.User user = restClient
            .get()
            .uri(request.getClientRegistration().getProviderDetails().getUserInfoEndpoint().getUri())
            .headers(headers -> headers.setBearerAuth(request.getAccessToken().getTokenValue()))
            .retrieve()
            .body(DiscordMember.User.class);

        return Optional
            .ofNullable(user)
            .map(DiscordMember.User::id)
            .orElseThrow(() -> loginFailure(LoginError.DISCORD_UNAVAILABLE));
    }

    private DiscordMember getMember(String userId) {
        return discordClient.findMember(userId).orElseThrow(() -> loginFailure(LoginError.NOT_MEMBER));
    }

    private OAuth2AuthenticationException loginFailure(LoginError error) {
        return new OAuth2AuthenticationException(new OAuth2Error(error.code()));
    }
}
