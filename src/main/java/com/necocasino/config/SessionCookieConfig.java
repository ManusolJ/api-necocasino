package com.necocasino.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.boot.session.autoconfigure.DefaultCookieSerializerCustomizer;

/**
 * Sends the session id as it is. Decoding it from base64, the default, lets a hand-made cookie hold bytes that Postgres
 * refuses, which would be a 500 instead of an unknown session.
 */
@Configuration
public class SessionCookieConfig {

    @Bean
    DefaultCookieSerializerCustomizer plainSessionIds() {
        return serializer -> serializer.setUseBase64Encoding(false);
    }
}
