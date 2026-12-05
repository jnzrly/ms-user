package com.commercex.common.exception;

/**
 * Base class for errors where a request conflicts with existing state in any module.
 * Mapped to HTTP 409.
 */
public abstract class ConflictException extends RuntimeException {

    protected ConflictException(String message) {
        super(message);
    }
}
