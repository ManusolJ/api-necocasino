package com.necocasino.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpStatus;
import org.springframework.http.converter.FormHttpMessageConverter;

import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.config.Customizer;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;

import org.springframework.web.client.RestClient;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import jakarta.servlet.DispatcherType;

import com.necocasino.error.ErrorCode;
import com.necocasino.error.ErrorWriter;
import com.necocasino.identity.DiscordUserService;
import com.necocasino.identity.LoginFailureHandler;

import java.time.Duration;
import java.util.List;

/**
 * Discord login, and who may call what: health is public, `/api/admin` is for admins and everything else needs a
 * session; CORS lets only the site call with credentials. No request cache: login always returns to the site, so an
 * anonymous request must not create a session row.
 */
@Configuration
public class SecurityConfig {

    /** Browsers forget a preflight after five seconds unless told otherwise, and games ask all the time. */
    private static final Duration PREFLIGHT_MAX_AGE = Duration.ofHours(1);

    private final ErrorWriter errorWriter;
    private final CasinoProperties casinoProperties;

    public SecurityConfig(ErrorWriter errorWriter, CasinoProperties casinoProperties) {
        this.errorWriter = errorWriter;
        this.casinoProperties = casinoProperties;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        DiscordUserService discordUserService,
        LoginFailureHandler loginFailureHandler,
        OAuth2AuthorizedClientRepository authorizedClientRepository,
        OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenResponseClient) throws Exception {
        return http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.requireCsrfProtectionMatcher(writesWithASession()))
            .requestCache(cache -> cache.disable())
            .authorizeHttpRequests(requests -> requests
                .dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers("/actuator/health")
                .permitAll()
                .requestMatchers("/api/admin/**")
                .access(onlyAdmins())
                .anyRequest()
                .authenticated())
            .oauth2Login(login -> login
                .authorizedClientRepository(authorizedClientRepository)
                .tokenEndpoint(token -> token.accessTokenResponseClient(tokenResponseClient))
                .userInfoEndpoint(userInfo -> userInfo.userService(discordUserService))
                .successHandler(returnToTheSite())
                .failureHandler(loginFailureHandler))
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint(notAuthenticated())
                .accessDeniedHandler(refused()))
            .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(casinoProperties.frontendUrl()));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "QUERY"));
        configuration.setAllowedHeaders(List.of("Content-Type", "Idempotency-Key", "X-CSRF-TOKEN"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(PREFLIGHT_MAX_AGE);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    /** Spring's own client has no timeouts; this one takes them from `spring.http.clients.*`. */
    @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenResponseClient(
        RestClient.Builder builder) {
        RestClient restClient = builder
            .configureMessageConverters(converters -> converters
                .disableDefaults()
                .addCustomConverter(new FormHttpMessageConverter())
                .addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter()))
            .build();

        RestClientAuthorizationCodeTokenResponseClient client = new RestClientAuthorizationCodeTokenResponseClient();
        client.setRestClient(restClient);

        return client;
    }

    /**
     * Without a session there is nothing to forge, and checking the token would create one: those writes fall through to
     * the 401. The session comes first in the check, so every request reads it here: with the database down that fails
     * where DatabaseDownFilter can answer, and not inside the OAuth filters, which would turn it into a 500.
     */
    private RequestMatcher writesWithASession() {
        return new AndRequestMatcher(
            request -> request.getSession(false) != null,
            CsrfFilter.DEFAULT_CSRF_MATCHER);
    }

    private AuthenticationSuccessHandler returnToTheSite() {
        SimpleUrlAuthenticationSuccessHandler handler =
            new SimpleUrlAuthenticationSuccessHandler(casinoProperties.frontendUrl() + "/");
        handler.setAlwaysUseDefaultTargetUrl(true);

        return handler;
    }

    private AuthenticationEntryPoint notAuthenticated() {
        return (request, response, exception) -> errorWriter.write(response, ErrorCode.NOT_AUTHENTICATED);
    }

    /** Asked on every request, so an admin taken off the list stops being one without logging out. */
    private AuthorizationManager<RequestAuthorizationContext> onlyAdmins() {
        return (authentication, context) -> new AuthorizationDecision(
            casinoProperties.isAdmin(authentication.get().getName()));
    }

    /** What a logged-in user can be refused for: a write without its token, or not being an admin. */
    private AccessDeniedHandler refused() {
        return (request, response, exception) -> errorWriter.write(
            response,
            exception instanceof CsrfException ? ErrorCode.CSRF_INVALID : ErrorCode.NOT_ADMIN);
    }
}
