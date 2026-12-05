package com.commercex.user.service;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.User;
import com.commercex.user.entity.UserStatus;
import com.commercex.user.exception.DuplicateEmailException;
import com.commercex.user.exception.DuplicateUsernameException;
import com.commercex.user.exception.UserNotFoundException;
import com.commercex.user.mapper.UserMapper;
import com.commercex.user.repository.UserRepository;
import com.commercex.user.service.impl.UserServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests: no Spring context, no database. The repository and encoder are mocks;
 * the mapper is real because it is plain code with no dependencies.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userRepository, new UserMapper(), passwordEncoder);
    }

    private static CreateUserRequest createRequest() {
        return new CreateUserRequest("John", "Doe", "JohnDoe", "John@Example.com",
                "secret-password", "+994501234567");
    }

    private static UpdateUserRequest updateRequest() {
        return new UpdateUserRequest("Johnny", "Doe", "johnny", "johnny@example.com",
                null, UserStatus.BLOCKED);
    }

    @Test
    void create_hashesPasswordAndSaves() {
        when(passwordEncoder.encode("secret-password")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.create(createRequest());

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getPassword()).isEqualTo("hashed");
        assertThat(saved.getValue().getEmail()).isEqualTo("john@example.com");   // normalized
        assertThat(saved.getValue().getUsername()).isEqualTo("johndoe");         // normalized
        assertThat(response.username()).isEqualTo("johndoe");
    }

    @Test
    void create_rejectsDuplicateUsername() {
        when(userRepository.existsByUsername("johndoe")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(createRequest()))
                .isInstanceOf(DuplicateUsernameException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void create_rejectsDuplicateEmail() {
        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(createRequest()))
                .isInstanceOf(DuplicateEmailException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void getById_throwsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getById(id))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    @Test
    void update_appliesChangesAndKeepsPassword() {
        UUID id = UUID.randomUUID();
        User existing = new User();
        existing.setPassword("hashed");
        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(userRepository.saveAndFlush(existing)).thenReturn(existing);

        UserResponse response = userService.update(id, updateRequest());

        assertThat(response.username()).isEqualTo("johnny");
        assertThat(response.status()).isEqualTo(UserStatus.BLOCKED);
        assertThat(existing.getPassword()).isEqualTo("hashed");
    }

    @Test
    void update_rejectsUsernameTakenByAnotherUser() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(new User()));
        when(userRepository.existsByUsernameAndIdNot("johnny", id)).thenReturn(true);

        assertThatThrownBy(() -> userService.update(id, updateRequest()))
                .isInstanceOf(DuplicateUsernameException.class);
    }

    @Test
    void delete_throwsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.delete(id))
                .isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).delete(any());
    }

    @Test
    void update_rejectsEmailTakenByAnotherUser() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(new User()));
        when(userRepository.existsByEmailAndIdNot("johnny@example.com", id)).thenReturn(true);

        assertThatThrownBy(() -> userService.update(id, updateRequest()))
                .isInstanceOf(DuplicateEmailException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void update_throwsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.update(id, updateRequest()))
                .isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }
}
