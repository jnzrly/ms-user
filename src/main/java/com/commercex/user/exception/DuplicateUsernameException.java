package com.commercex.user.exception;

import com.commercex.common.exception.ConflictException;

// The value is deliberately not echoed back: the client already knows what it sent,
// and the message would otherwise carry personal data into API and proxy logs.
public class DuplicateUsernameException extends ConflictException {

    public DuplicateUsernameException() {
        super("Username is already taken");
    }
}
