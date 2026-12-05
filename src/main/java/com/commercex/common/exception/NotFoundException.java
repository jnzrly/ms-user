package com.commercex.common.exception;

/**
 * Base class for "resource not found" errors in any module. Mapped to HTTP 404.
 */
public abstract class NotFoundException extends RuntimeException {

    protected NotFoundException(String message) {
        super(message);
    }
}
