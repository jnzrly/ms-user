package com.commercex.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * A platform user. The table is created by Liquibase
 * ({@code db/changelog/changes/001-create-users-table.yaml}); these mappings must match it,
 * which Hibernate checks on startup ({@code ddl-auto: validate}). Unique and check
 * constraints live in the changelog only: Hibernate never creates schema here.
 * <p>
 * Lombok's {@code @Data} / {@code @EqualsAndHashCode} / {@code @ToString} are deliberately
 * not used: generated equals/hashCode misbehave with a generated id, and a generated
 * toString would print the password hash into logs.
 * <p>
 * Setters exist only for fields business code may change; id and timestamps are managed
 * by JPA and the lifecycle callbacks below.
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Setter
    @Column(name = "first_name", nullable = false, length = 50)
    private String firstName;

    @Setter
    @Column(name = "last_name", nullable = false, length = 50)
    private String lastName;

    @Setter
    @Column(nullable = false, length = 50)
    private String username;

    @Setter
    @Column(nullable = false, length = 100)
    private String email;

    // Always a BCrypt hash, set by the service layer
    @Setter
    @Column(nullable = false, length = 100)
    private String password;

    @Setter
    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    // Both timestamps are UTC (the column has no time zone)
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = nowUtc();
        createdAt = now;
        updatedAt = now;
        if (status == null) {
            status = UserStatus.ACTIVE;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = nowUtc();
    }

    // Always UTC, so values don't depend on the server's time zone (a laptop at +04:00 vs a
    // container at UTC). Truncated to microseconds, PostgreSQL's precision, so API responses
    // match what is stored.
    private static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }
}
