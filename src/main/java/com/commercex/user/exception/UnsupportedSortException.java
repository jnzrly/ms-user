package com.commercex.user.exception;

import com.commercex.common.exception.BadRequestException;

import java.util.Collection;

// The rejected value is deliberately not echoed back (same rule as the other messages):
// the client knows what it sent; the message names what is allowed instead.
public class UnsupportedSortException extends BadRequestException {

    public UnsupportedSortException(Collection<String> sortableFields) {
        super("Sorting is supported only by: " + String.join(", ", sortableFields));
    }
}
