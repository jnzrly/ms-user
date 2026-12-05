package com.commercex.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Exposes a BCrypt {@link PasswordEncoder}.
 * <p>
 * Only the small {@code spring-security-crypto} library is on the classpath, so this does not
 * turn on Spring Security's filter chain. Services depend on the {@link PasswordEncoder}
 * interface, so the algorithm can change later without touching business code.
 */
@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
