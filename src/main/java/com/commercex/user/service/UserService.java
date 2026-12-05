package com.commercex.user.service;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;

import java.util.List;
import java.util.UUID;

/**
 * The user module's public API. Other modules (and, after extraction, other services)
 * should depend on this interface, never on the repository or the entity.
 */
public interface UserService {

    UserResponse create(CreateUserRequest request);

    List<UserResponse> getAll();

    UserResponse getById(UUID id);

    UserResponse update(UUID id, UpdateUserRequest request);

    void delete(UUID id);
}
