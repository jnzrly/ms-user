package com.commercex.user.mapper;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.User;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Converts between user DTOs and the {@link User} entity.
 * <p>
 * Written by hand rather than generated: with a handful of fields it is short, has no
 * annotation-processor magic, and every mapping decision is visible. The mapper never
 * touches the password: hashing is a business rule and lives in the service.
 */
@Component
public class UserMapper {

    // id, status and timestamps are set by JPA lifecycle callbacks; password by the service
    public User toEntity(CreateUserRequest request) {
        User user = new User();
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setPhoneNumber(request.phoneNumber());
        return user;
    }

    public void updateEntity(UpdateUserRequest request, User user) {
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setPhoneNumber(request.phoneNumber());
        user.setStatus(request.status());
    }

    public UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getStatus(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    public List<UserResponse> toResponseList(List<User> users) {
        return users.stream().map(this::toResponse).toList();
    }
}
