package com.necocasino.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.necocasino.identity.LastSeenInterceptor;

/** What runs before the controllers of the API. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final LastSeenInterceptor lastSeenInterceptor;

    public WebConfig(LastSeenInterceptor lastSeenInterceptor) {
        this.lastSeenInterceptor = lastSeenInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(lastSeenInterceptor).addPathPatterns("/api/**");
    }
}
