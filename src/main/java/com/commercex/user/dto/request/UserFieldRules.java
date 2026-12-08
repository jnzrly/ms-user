package com.commercex.user.dto.request;

/**
 * Validation rules used by more than one user request DTO, kept in one place so that
 * {@link CreateUserRequest} and {@link UpdateUserRequest} cannot drift apart.
 */
final class UserFieldRules {

    // Checked after lower-casing, so only lowercase letters can remain
    static final String USERNAME_PATTERN = "^[a-z0-9._-]+$";
    static final String USERNAME_MESSAGE = "may contain only letters, digits, '.', '_' and '-'";

    static final String PHONE_PATTERN = "^\\+?[0-9]{7,15}$";
    static final String PHONE_MESSAGE = "must be 7-15 digits, optionally starting with '+'";

    private UserFieldRules() {}
}
