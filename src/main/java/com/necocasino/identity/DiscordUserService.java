package com.necocasino.identity;

import org.springframework.stereotype.Service;

import org.springframework.boot.restclient.RestTemplateBuilder;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;

import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

/**
 * Turns a Discord login into a player. Membership is checked here, before Spring Security authenticates the session, so
 * a user outside the guild never holds one. The principal keeps only the Discord id.
 */
@Service
public class DiscordUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private static final String ID_ATTRIBUTE = "id";

    private final DiscordClient discordClient;
    private final PlayerRepository playerRepository;
    private final DefaultOAuth2UserService userInfoService;

    public DiscordUserService(
        DiscordClient discordClient, PlayerRepository playerRepository, RestTemplateBuilder restTemplateBuilder) {
        this.discordClient = discordClient;
        this.playerRepository = playerRepository;
        this.userInfoService = new DefaultOAuth2UserService();
        this.userInfoService.setRestOperations(restTemplateBuilder.build());
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        OAuth2User user = userInfoService.loadUser(request);

        playerRepository.saveProfile(Player.from(getMember(user.getName())));

        Map<String, Object> attributes = Map.of(ID_ATTRIBUTE, user.getName());

        return new DefaultOAuth2User(List.of(new OAuth2UserAuthority(attributes)), attributes, ID_ATTRIBUTE);
    }

    private DiscordMember getMember(String userId) {
        try {
            return discordClient.findMember(userId).orElseThrow(() -> loginFailure(LoginError.NOT_MEMBER));
        } catch (RestClientException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error(LoginError.DISCORD_UNAVAILABLE.code()), ex);
        }
    }

    private OAuth2AuthenticationException loginFailure(LoginError error) {
        return new OAuth2AuthenticationException(new OAuth2Error(error.code()));
    }
}
