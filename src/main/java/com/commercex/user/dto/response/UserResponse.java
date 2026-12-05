package com.commercex.user.dto.response;

import com.commercex.user.entity.UserStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * What the API returns for a user. There is deliberately no password field:
 * a response DTO can only expose what it declares.
 */
public record UserResponse(
        UUID id,
        String firstName,
        String lastName,
        String username,
        String email,
        String phoneNumber,
        UserStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
