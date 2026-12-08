package com.commercex.user.dto.request;

import com.commercex.user.entity.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import static com.commercex.user.dto.request.InputNormalizer.blankToNull;
import static com.commercex.user.dto.request.InputNormalizer.lowerCase;
import static com.commercex.user.dto.request.InputNormalizer.trim;
import static com.commercex.user.dto.request.UserFieldRules.PHONE_MESSAGE;
import static com.commercex.user.dto.request.UserFieldRules.PHONE_PATTERN;
import static com.commercex.user.dto.request.UserFieldRules.USERNAME_MESSAGE;
import static com.commercex.user.dto.request.UserFieldRules.USERNAME_PATTERN;

/**
 * Body of {@code PUT /api/v1/users/{id}}. PUT replaces the whole editable state, so every
 * field except phoneNumber is required (sending phoneNumber as null or "" clears it).
 * <p>
 * The password is intentionally not editable here: changing a password needs its own flow
 * (verify the current password, invalidate sessions), which arrives with authentication.
 */
public record UpdateUserRequest(
        @NotBlank @Size(max = 50) String firstName,

        @NotBlank @Size(max = 50) String lastName,

        // Checked after lower-casing (see UserFieldRules)
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = USERNAME_PATTERN, message = USERNAME_MESSAGE)
        String username,

        @NotBlank @Email @Size(max = 100) String email,

        @Pattern(regexp = PHONE_PATTERN, message = PHONE_MESSAGE)
        String phoneNumber,

        @NotNull UserStatus status) {
    public UpdateUserRequest {
        firstName = trim(firstName);
        lastName = trim(lastName);
        username = lowerCase(username);
        email = lowerCase(email);
        phoneNumber = blankToNull(phoneNumber);
    }
}
