package com.commercex.user.dto.request;

import com.commercex.common.validation.MaxBytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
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
 * Body of {@code POST /api/v1/users}.
 * <p>
 * The compact constructor normalizes input before validation runs, so
 * "John@Example.com " and "john@example.com" count as the same email,
 * and "JohnDoe" and "johndoe" as the same username.
 */
public record CreateUserRequest(
        @NotBlank @Size(max = 50) String firstName,

        @NotBlank @Size(max = 50) String lastName,

        // Checked after lower-casing (see UserFieldRules)
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = USERNAME_PATTERN, message = USERNAME_MESSAGE)
        String username,

        @NotBlank @Email @Size(max = 100) String email,

        // BCrypt rejects passwords longer than 72 *bytes* (not characters)
        @NotBlank @Size(min = 8, message = "must be at least 8 characters long") @MaxBytes(72)
        String password,

        @Pattern(regexp = PHONE_PATTERN, message = PHONE_MESSAGE)
        String phoneNumber) {
    public CreateUserRequest {
        firstName = trim(firstName);
        lastName = trim(lastName);
        username = lowerCase(username);
        email = lowerCase(email);
        phoneNumber = blankToNull(phoneNumber);
    }
}
