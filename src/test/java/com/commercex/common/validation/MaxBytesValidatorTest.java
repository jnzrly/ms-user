package com.commercex.common.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs {@link MaxBytes} through a real Bean Validation engine, so the annotation, the
 * validator and the message are tested together. The limit is 4 bytes to keep values short;
 * every case sits on the boundary, where an off-by-one ({@code <} vs {@code <=}) or counting
 * characters instead of bytes would make a test fail.
 */
class MaxBytesValidatorTest {

    private record Sample(@MaxBytes(4) String value) {}

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    private static Set<ConstraintViolation<Sample>> validate(String value) {
        return validator.validate(new Sample(value));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "", // 0 bytes
                "abcd", // 4 bytes: exactly the limit
                "üü", // 2 characters, 4 bytes: exactly the limit
                "a€" // 2 characters, 1 + 3 = 4 bytes: exactly the limit
            })
    void isValid_acceptsValuesUpToTheLimit(String value) {
        assertThat(validate(value)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "abcde", // 5 bytes: one over the limit
                "üüa", // 3 characters, 5 bytes: short in characters, too long in bytes
                "ab€" // 3 characters, 5 bytes
            })
    void isValid_rejectsValuesOverTheLimit(String value) {
        assertThat(validate(value))
                .singleElement()
                .extracting(ConstraintViolation::getMessage)
                .isEqualTo("must be at most 4 bytes long (UTF-8)");
    }

    @Test
    void isValid_acceptsNull() {
        // null is @NotNull's job; @MaxBytes must not fail (or throw) on it
        assertThat(validate(null)).isEmpty();
    }
}
