package com.commercex.user.mapper;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.request.UpdateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.User;
import com.commercex.user.entity.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every field gets a distinct value, so a missing, swapped or copied-twice mapping
 * (e.g. firstName written into lastName) makes a test fail.
 */
class UserMapperTest {

    private final UserMapper mapper = new UserMapper();

    private static User storedUser() {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", UUID.fromString("72994499-c7f2-4769-956c-42c19a842be7"));
        user.setFirstName("Aysel");
        user.setLastName("Mammadova");
        user.setUsername("aysel.m");
        user.setEmail("aysel@example.com");
        user.setPassword("$2a$10$hash");
        user.setPhoneNumber("+994501234567");
        user.setStatus(UserStatus.BLOCKED);
        ReflectionTestUtils.setField(user, "createdAt", LocalDateTime.of(2026, 1, 2, 3, 4, 5, 6_000));
        ReflectionTestUtils.setField(user, "updatedAt", LocalDateTime.of(2026, 6, 7, 8, 9, 10, 11_000));
        return user;
    }

    @Test
    void toEntity_copiesEveryRequestField() {
        var request = new CreateUserRequest(
                "Aysel", "Mammadova", "aysel.m", "aysel@example.com", "Str0ngPass!", "+994501234567");

        User user = mapper.toEntity(request);

        assertThat(user.getFirstName()).isEqualTo("Aysel");
        assertThat(user.getLastName()).isEqualTo("Mammadova");
        assertThat(user.getUsername()).isEqualTo("aysel.m");
        assertThat(user.getEmail()).isEqualTo("aysel@example.com");
        assertThat(user.getPhoneNumber()).isEqualTo("+994501234567");
    }

    @Test
    void toEntity_leavesPasswordIdStatusAndTimestampsToOthers() {
        // The raw password must never reach the entity: the service stores the hash
        var request = new CreateUserRequest("Aysel", "Mammadova", "aysel.m", "aysel@example.com", "Str0ngPass!", null);

        User user = mapper.toEntity(request);

        assertThat(user.getPassword()).isNull();
        assertThat(user.getId()).isNull();
        assertThat(user.getStatus()).isNull(); // defaulted by @PrePersist
        assertThat(user.getCreatedAt()).isNull();
        assertThat(user.getUpdatedAt()).isNull();
    }

    @Test
    void updateEntity_overwritesEveryEditableField() {
        User user = storedUser();
        var request = new UpdateUserRequest(
                "Leyla", "Aliyeva", "leyla.a", "leyla@example.com", "+994551112233", UserStatus.ACTIVE);

        mapper.updateEntity(request, user);

        assertThat(user.getFirstName()).isEqualTo("Leyla");
        assertThat(user.getLastName()).isEqualTo("Aliyeva");
        assertThat(user.getUsername()).isEqualTo("leyla.a");
        assertThat(user.getEmail()).isEqualTo("leyla@example.com");
        assertThat(user.getPhoneNumber()).isEqualTo("+994551112233");
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void updateEntity_clearsPhoneNumberAndKeepsPasswordAndIdentity() {
        User user = storedUser();
        var request =
                new UpdateUserRequest("Leyla", "Aliyeva", "leyla.a", "leyla@example.com", null, UserStatus.ACTIVE);

        mapper.updateEntity(request, user);

        assertThat(user.getPhoneNumber()).isNull(); // PUT replaces: null clears the field
        assertThat(user.getPassword()).isEqualTo("$2a$10$hash");
        assertThat(user.getId()).isEqualTo(UUID.fromString("72994499-c7f2-4769-956c-42c19a842be7"));
        assertThat(user.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 1, 2, 3, 4, 5, 6_000));
    }

    @Test
    void toResponse_copiesEveryFieldExceptThePassword() {
        UserResponse response = mapper.toResponse(storedUser());

        assertThat(response)
                .isEqualTo(new UserResponse(
                        UUID.fromString("72994499-c7f2-4769-956c-42c19a842be7"),
                        "Aysel",
                        "Mammadova",
                        "aysel.m",
                        "aysel@example.com",
                        "+994501234567",
                        UserStatus.BLOCKED,
                        LocalDateTime.of(2026, 1, 2, 3, 4, 5, 6_000),
                        LocalDateTime.of(2026, 6, 7, 8, 9, 10, 11_000)));
    }

    @Test
    void toResponseList_mapsEveryUserInOrder() {
        User first = storedUser();
        User second = storedUser();
        second.setUsername("second");

        List<UserResponse> responses = mapper.toResponseList(List.of(first, second));

        assertThat(responses).extracting(UserResponse::username).containsExactly("aysel.m", "second");
    }

    @Test
    void toResponseList_returnsEmptyListForNoUsers() {
        assertThat(mapper.toResponseList(List.of())).isEmpty();
    }
}
