package com.commercex.user.service.impl;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.User;
import com.commercex.user.exception.DuplicateEmailException;
import com.commercex.user.exception.DuplicateUsernameException;
import com.commercex.user.exception.UserNotFoundException;
import com.commercex.user.mapper.UserMapper;
import com.commercex.user.repository.UserRepository;
import com.commercex.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Business rules for users.
 * <p>
 * Uniqueness is checked here to give clear error messages, and enforced again by unique
 * constraints in the database: two concurrent requests can both pass the check, and then
 * the constraint rejects one of them (handled as 409 by the global exception handler).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true) // default for reads; write methods override it below
public class UserServiceImpl implements UserService {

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
        return userMapper.toResponse(userRepository.save(user));
    }

    @Override
    public List<UserResponse> getAll() {
        return userMapper.toResponseList(userRepository.findAll());
    }

    @Override
    public UserResponse getById(UUID id) {
        return userMapper.toResponse(findUser(id));
    }

    @Override
    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request) {
        User user = findUser(id);

        if (userRepository.existsByUsernameAndIdNot(request.username(), id)) {
            throw new DuplicateUsernameException();
        }
        if (userRepository.existsByEmailAndIdNot(request.email(), id)) {
            throw new DuplicateEmailException();
        }

        userMapper.updateEntity(request, user);
        // Flushing now runs @PreUpdate, so the response carries the new updatedAt.
        // (Without it, the UPDATE would only happen at commit, after the response was built.)
        return userMapper.toResponse(userRepository.saveAndFlush(user));
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        userRepository.delete(findUser(id));
    }

    private User findUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
    }
}
