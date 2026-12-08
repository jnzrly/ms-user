package com.commercex.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;

public class MaxBytesValidator implements ConstraintValidator<MaxBytes, String> {

    private int maxBytes;

    @Override
    public void initialize(MaxBytes constraint) {
        this.maxBytes = constraint.value();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        // Every Java char becomes 1 to 3 bytes in UTF-8 (a surrogate pair: 2 chars, 4 bytes),
        // so most values are decided by their length alone, without encoding them.
        long chars = value.length();
        if (chars > maxBytes) {
            return false;
        }
        if (chars * 3 <= maxBytes) {
            return true;
        }
        return value.getBytes(StandardCharsets.UTF_8).length <= maxBytes;
    }
}
