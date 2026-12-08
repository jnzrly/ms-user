package com.commercex.user.service;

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
import com.commercex.user.service.impl.UserServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests: no Spring context, no database. The repository and encoder are mocks;
 * the mapper is real because it is plain code with no dependencies.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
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
        return new CreateUserRequest("John", "Doe", "JohnDoe", "John@Example.com", "secret-password", "+994501234567");
    }

    private static UpdateUserRequest updateRequest() {
        return new UpdateUserRequest("Johnny", "Doe", "johnny", "johnny@example.com", null, UserStatus.BLOCKED);
    }

    @Test
    void create_hashesPasswordAndSaves() {
        when(passwordEncoder.encode("secret-password")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.create(createRequest());

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getPassword()).isEqualTo("hashed");
        assertThat(saved.getValue().getEmail()).isEqualTo("john@example.com"); // normalized
        assertThat(saved.getValue().getUsername()).isEqualTo("johndoe"); // normalized
        assertThat(response.username()).isEqualTo("johndoe");
    }

    @Test
    void create_rejectsDuplicateUsername() {
        when(userRepository.existsByUsername("johndoe")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(createRequest())).isInstanceOf(DuplicateUsernameException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void create_rejectsDuplicateEmail() {
        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(createRequest())).isInstanceOf(DuplicateEmailException.class);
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

        assertThatThrownBy(() -> userService.delete(id)).isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).delete(any());
    }

    @Test
    void update_rejectsEmailTakenByAnotherUser() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(new User()));
        when(userRepository.existsByEmailAndIdNot("johnny@example.com", id)).thenReturn(true);

        assertThatThrownBy(() -> userService.update(id, updateRequest())).isInstanceOf(DuplicateEmailException.class);
        verify(userRepository, never()).flush();
    }

    @Test
    void create_doesNotHashPasswordWhenRequestIsRejected() {
        // BCrypt is deliberately slow: rejected requests must not pay for it
        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(createRequest())).isInstanceOf(DuplicateEmailException.class);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void create_returnsWhatTheDatabaseSaved() {
        // The response must come from the saved entity (it has the generated id), not the input
        User saved = new User();
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(saved, "id", id);
        saved.setUsername("johndoe");
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenReturn(saved);

        UserResponse response = userService.create(createRequest());

        assertThat(response.id()).isEqualTo(id);
    }

    @Test
    void getAll_mapsEveryUserOfThePage() {
        User first = new User();
        first.setUsername("first");
        User second = new User();
        second.setUsername("second");
        PageRequest request = PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(userRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(first, second), inv.getArgument(0), 5));

        Page<UserResponse> page = userService.getAll(request);

        assertThat(page.getContent()).extracting(UserResponse::username).containsExactly("first", "second");
        assertThat(page.getNumber()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(2);
        assertThat(page.getTotalElements()).isEqualTo(5);
    }

    @Test
    void getAll_addsIdAsLastSortKeySoPagesAreStable() {
        when(userRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

        userService.getAll(PageRequest.of(3, 20, Sort.by(Sort.Direction.DESC, "createdAt")));

        ArgumentCaptor<Pageable> queried = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findAll(queried.capture());
        assertThat(queried.getValue())
                .isEqualTo(PageRequest.of(3, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"createdAt", "updatedAt", "username", "email"})
    void getAll_acceptsEverySortableField(String field) {
        when(userRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

        assertThat(userService.getAll(PageRequest.of(0, 20, Sort.by(field)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "id", "phoneNumber", "createdat", "unknown"})
    void getAll_rejectsFieldsThatAreNotSortable(String field) {
        // a valid field first: every sort key is checked, not only the first one
        PageRequest request = PageRequest.of(0, 20, Sort.by("createdAt", field));

        assertThatThrownBy(() -> userService.getAll(request))
                .isInstanceOf(UnsupportedSortException.class)
                .hasMessage("Sorting is supported only by: createdAt, updatedAt, username, email");
        verifyNoInteractions(userRepository);
    }

    @Test
    void update_skipsUniquenessQueriesWhenUsernameAndEmailAreUnchanged() {
        UUID id = UUID.randomUUID();
        User existing = new User();
        existing.setUsername("johnny");
        existing.setEmail("johnny@example.com");
        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        userService.update(id, updateRequest());

        verify(userRepository, never()).existsByUsernameAndIdNot(any(), any());
        verify(userRepository, never()).existsByEmailAndIdNot(any(), any());
    }

    @Test
    void update_checksOnlyTheEmailWhenOnlyTheEmailChanged() {
        UUID id = UUID.randomUUID();
        User existing = new User();
        existing.setUsername("johnny");
        existing.setEmail("old@example.com");
        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        userService.update(id, updateRequest());

        verify(userRepository, never()).existsByUsernameAndIdNot(any(), any());
        verify(userRepository).existsByEmailAndIdNot("johnny@example.com", id);
    }

    @Test
    void update_checksOnlyTheUsernameWhenOnlyTheUsernameChanged() {
        UUID id = UUID.randomUUID();
        User existing = new User();
        existing.setUsername("old");
        existing.setEmail("johnny@example.com");
        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        userService.update(id, updateRequest());

        verify(userRepository).existsByUsernameAndIdNot("johnny", id);
        verify(userRepository, never()).existsByEmailAndIdNot(any(), any());
    }

    @Test
    void update_flushesWithoutSavingTheManagedUser() {
        // flush() runs @PreUpdate before the response is built; save() would only merge an
        // entity that is already managed
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(new User()));

        userService.update(id, updateRequest());

        verify(userRepository).flush();
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void getById_returnsTheUser() {
        UUID id = UUID.randomUUID();
        User user = new User();
        user.setUsername("johndoe");
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        assertThat(userService.getById(id).username()).isEqualTo("johndoe");
    }

    @Test
    void delete_removesTheFoundUser() {
        UUID id = UUID.randomUUID();
        User user = new User();
        when(userRepository.findById(id)).thenReturn(Optional.of(user));

        userService.delete(id);

        verify(userRepository).delete(user);
    }

    @Test
    void update_checksUniquenessAgainstOtherUsersOnly() {
        // The *AndIdNot queries exclude the user being updated, so keeping your own
        // username and email is allowed
        UUID id = UUID.randomUUID();
        User existing = new User();
        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        userService.update(id, updateRequest());

        verify(userRepository).existsByUsernameAndIdNot("johnny", id);
        verify(userRepository).existsByEmailAndIdNot("johnny@example.com", id);
        verify(userRepository, never()).existsByUsername(any());
        verify(userRepository, never()).existsByEmail(any());
    }

    @Test
    void changesAreLoggedWithTheIdButNoPersonalData(CapturedOutput output) {
        User saved = new User();
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(saved, "id", id);
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(userRepository.findById(id)).thenReturn(Optional.of(saved));

        userService.create(createRequest());
        userService.update(id, updateRequest());
        userService.delete(id);

        assertThat(output)
                .contains("User created: id=" + id)
                .contains("User updated: id=" + id + ", status=BLOCKED")
                .contains("User deleted: id=" + id)
                .doesNotContain("example.com") // email
                .doesNotContain("johndoe") // username
                .doesNotContain("+994501234567") // phone
                .doesNotContain("secret-password");
    }

    @Test
    void changesAreLoggedOnlyAfterTheTransactionCommitted(CapturedOutput output) {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.of(new User()));
        TransactionSynchronizationManager.initSynchronization();
        try {
            userService.delete(id);
            assertThat(output).doesNotContain("User deleted"); // not yet committed

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            assertThat(output).contains("User deleted: id=" + id);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void update_throwsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.update(id, updateRequest())).isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).flush();
    }
}
