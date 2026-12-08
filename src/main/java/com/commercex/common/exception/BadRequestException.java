package com.commercex.common.exception;

/**
 * Base class for errors where a request is well-formed but asks for something the API does
 * not support (e.g. sorting by a field that is not sortable), in any module. Mapped to
 * HTTP 400. Bean Validation errors on request bodies do not use it: Spring reports those.
 */
public abstract class BadRequestException extends RuntimeException {

    protected BadRequestException(String message) {
        super(message);
    }
}
