package com.commercex.user.dto.request;

import java.util.Locale;

/**
 * Normalization shared by the user request DTOs. It runs in their constructors, i.e. before
 * validation, so validation and uniqueness checks always see the canonical value.
 */
final class InputNormalizer {

    private InputNormalizer() {
    }

    static String trim(String value) {
        return value == null ? null : value.trim();
    }

    // Usernames and emails are case-insensitive identifiers: "JohnDoe" and "johndoe"
    // must not belong to two different users.
    static String lowerCase(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    // Forms often send "" for an empty optional field; treat it as "not provided".
    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
