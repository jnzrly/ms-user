package com.commercex.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordEncoderConfigTest {

    private final PasswordEncoder encoder = new PasswordEncoderConfig().passwordEncoder();

    @Test
    void passwordEncoder_producesBcryptHashesWithStrength10() {
        String hash = encoder.encode("secret-password");

        // $2a$ = BCrypt, 10 = cost factor; 60 characters fit the 100-character column
        assertThat(hash).startsWith("$2a$10$").hasSize(60).doesNotContain("secret-password");
    }

    @Test
    void passwordEncoder_matchesOnlyTheOriginalPassword() {
        String hash = encoder.encode("secret-password");

        assertThat(encoder.matches("secret-password", hash)).isTrue();
        assertThat(encoder.matches("Secret-password", hash)).isFalse();
    }

    @Test
    void passwordEncoder_saltsEveryHash() {
        // Same password, different hashes: identical passwords are not visible in the database
        assertThat(encoder.encode("secret-password")).isNotEqualTo(encoder.encode("secret-password"));
    }
}
