package com.commercex.user.service.impl;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.User;
import com.commercex.user.entity.UserStatus;
import com.commercex.user.exception.DuplicateEmailException;
import com.commercex.user.exception.DuplicateUsernameException;
import com.commercex.user.exception.UnsupportedSortException;
import com.commercex.user.exception.UserNotFoundException;
import com.commercex.user.mapper.UserMapper;
import com.commercex.user.repository.UserRepository;
import com.commercex.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

/**
 * Business rules for users.
 * <p>
 * Uniqueness is checked here to give clear error messages, and enforced again by unique
 * constraints in the database: two concurrent requests can both pass the check, and then
 * the constraint rejects one of them (handled as 409 by the global exception handler).
 * <p>
 * Changes are logged at INFO with the user id only (no names, email or phone: personal
 * data), and only after the transaction committed, so a rolled-back change is never logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true) // default for reads; write methods override it below
public class UserServiceImpl implements UserService {

    // Fields GET /api/v1/users can be sorted by (API name = entity field name). Anything else
    // is rejected: sorting by e.g. the password hash would leak information about it.
    public static final List<String> SORTABLE_FIELDS = List.of("createdAt", "updatedAt", "username", "email");

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public UserResponse create(CreateUserRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new DuplicateUsernameException();
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new DuplicateEmailException();
        }

        User user = userMapper.toEntity(request);
        user.setPassword(passwordEncoder.encode(request.password()));
        User saved = userRepository.save(user);
        afterCommit(() -> log.atInfo().addKeyValue("user.id", saved.getId()).log("User created: id={}", saved.getId()));
        return userMapper.toResponse(saved);
    }

    @Override
    public Page<UserResponse> getAll(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new UnsupportedSortException(SORTABLE_FIELDS);
            }
        }
        // id as the last sort key: users with equal values (e.g. the same createdAt) keep a
        // fixed order, so no user appears on two pages or on none.
        Pageable stable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));
        return userRepository.findAll(stable).map(userMapper::toResponse);
    }

    @Override
    public UserResponse getById(UUID id) {
        return userMapper.toResponse(findUser(id));
    }

    @Override
    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request) {
        User user = findUser(id);

        // Only a changed value can collide with another user, so an unchanged username or
        // email (the common case) costs no query. The unique constraints stay the safety net.
        if (!request.username().equals(user.getUsername())
                && userRepository.existsByUsernameAndIdNot(request.username(), id)) {
            throw new DuplicateUsernameException();
        }
        if (!request.email().equals(user.getEmail()) && userRepository.existsByEmailAndIdNot(request.email(), id)) {
            throw new DuplicateEmailException();
        }

        userMapper.updateEntity(request, user);
        // The user is managed, so save() is not needed. Flushing now runs @PreUpdate, so the
        // response carries the new updatedAt (otherwise the UPDATE would only happen at
        // commit, after the response was built).
        userRepository.flush();
        UserStatus status = user.getStatus();
        afterCommit(() -> log.atInfo().addKeyValue("user.id", id).log("User updated: id={}, status={}", id, status));
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        userRepository.delete(findUser(id));
        afterCommit(() -> log.atInfo().addKeyValue("user.id", id).log("User deleted: id={}", id));
    }

    // Runs the action once the surrounding transaction has committed. Without an active
    // transaction (plain unit tests) it runs immediately.
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private User findUser(UUID id) {
        return userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
    }
}
