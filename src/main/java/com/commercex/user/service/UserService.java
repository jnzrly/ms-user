package com.commercex.user.service;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * The user module's public API. Other modules (and, after extraction, other services)
 * should depend on this interface, never on the repository or the entity.
 */
public interface UserService {

    UserResponse create(CreateUserRequest request);

    // One page of users; sorting only by the service's sortable fields, otherwise 400
    Page<UserResponse> getAll(Pageable pageable);

    UserResponse getById(UUID id);

    UserResponse update(UUID id, UpdateUserRequest request);

    void delete(UUID id);
}
