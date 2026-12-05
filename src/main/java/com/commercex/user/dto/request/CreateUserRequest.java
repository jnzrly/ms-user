package com.commercex.user.dto.request;

import com.commercex.common.validation.MaxBytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import static com.commercex.user.dto.request.InputNormalizer.blankToNull;
import static com.commercex.user.dto.request.InputNormalizer.lowerCase;
import static com.commercex.user.dto.request.InputNormalizer.trim;

/**
 * Body of {@code POST /api/v1/users}.
 * <p>
 * The compact constructor normalizes input before validation runs, so
 * "John@Example.com " and "john@example.com" count as the same email,
 * and "JohnDoe" and "johndoe" as the same username.
 */
public record CreateUserRequest(

        @NotBlank @Size(max = 50)
        String firstName,

        @NotBlank @Size(max = 50)
        String lastName,

        // Checked after lower-casing, so only lowercase letters can remain
        @NotBlank @Size(min = 3, max = 50)
        @Pattern(regexp = "^[a-z0-9._-]+$",
                message = "may contain only letters, digits, '.', '_' and '-'")
        String username,

        @NotBlank @Email @Size(max = 100)
        String email,

        // BCrypt rejects passwords longer than 72 *bytes* (not characters)
        @NotBlank @Size(min = 8, message = "must be at least 8 characters long") @MaxBytes(72)
        String password,

        @Pattern(regexp = "^\\+?[0-9]{7,15}$",
                message = "must be 7-15 digits, optionally starting with '+'")
        String phoneNumber
) {
    public CreateUserRequest {
        firstName = trim(firstName);
        lastName = trim(lastName);
        username = lowerCase(username);
        email = lowerCase(email);
        phoneNumber = blankToNull(phoneNumber);
    }
}
