package com.commercex.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The string's UTF-8 encoding must not be longer than {@link #value()} bytes.
 * <p>
 * {@code @Size} counts characters, which is not enough when a limit is in bytes:
 * "ə" or "ü" take 2 bytes, so 40 such characters are 80 bytes. BCrypt, for example,
 * rejects passwords longer than 72 bytes. {@code null} is valid (use {@code @NotNull}).
 */
@Documented
@Constraint(validatedBy = MaxBytesValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxBytes {

    int value();

    String message() default "must be at most {value} bytes long (UTF-8)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
