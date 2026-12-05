package com.commercex.user.exception;

import com.commercex.common.exception.NotFoundException;

import java.util.UUID;

public class UserNotFoundException extends NotFoundException {

    public UserNotFoundException(UUID id) {
        super("User not found with id: " + id);
    }
}
