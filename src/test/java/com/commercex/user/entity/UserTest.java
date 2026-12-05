package com.commercex.user.entity;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The JPA lifecycle callbacks, called directly (same package): no database needed.
 */
class UserTest {

    private static LocalDateTime utcNow() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    @Test
    void onCreate_setsBothTimestampsToTheSameUtcInstant() {
        User user = new User();

        user.onCreate();

        assertThat(user.getCreatedAt()).isNotNull().isEqualTo(user.getUpdatedAt());
        assertThat(Duration.between(user.getCreatedAt(), utcNow()).abs()).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void onCreate_truncatesTimestampsToMicroseconds() {
        // PostgreSQL stores microseconds; anything finer would differ between response and database
        User user = new User();

        user.onCreate();

        assertThat(user.getCreatedAt().getNano() % 1_000).isZero();
    }

    @Test
    void onCreate_defaultsStatusToActive() {
        User user = new User();

        user.onCreate();

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void onCreate_keepsAStatusThatWasAlreadySet() {
        User user = new User();
        user.setStatus(UserStatus.BLOCKED);

        user.onCreate();

        assertThat(user.getStatus()).isEqualTo(UserStatus.BLOCKED);
    }

    @Test
    void onUpdate_refreshesUpdatedAtAndKeepsCreatedAt() {
        User user = new User();
        LocalDateTime yesterday = utcNow().minusDays(1);
        ReflectionTestUtils.setField(user, "createdAt", yesterday);
        ReflectionTestUtils.setField(user, "updatedAt", yesterday);

        user.onUpdate();

        assertThat(user.getCreatedAt()).isEqualTo(yesterday);
        assertThat(Duration.between(user.getUpdatedAt(), utcNow()).abs()).isLessThan(Duration.ofSeconds(5));
        assertThat(user.getUpdatedAt().getNano() % 1_000).isZero();
    }
}
