package com.commercex.user.controller;

import com.commercex.user.dto.request.CreateUserRequest;
import com.commercex.user.dto.response.UserResponse;
import com.commercex.user.entity.UserStatus;
import com.commercex.user.exception.DuplicateEmailException;
import com.commercex.user.exception.UnsupportedSortException;
import com.commercex.user.exception.UserNotFoundException;
import com.commercex.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer slice test: only the controller, JSON handling, validation and the
 * global exception handler are loaded. The service is a mock.
 */
@WebMvcTest(UserController.class)
class UserControllerTest {

    private static final String VALID_BODY = """
            {"firstName":"John","lastName":"Doe","username":"johndoe",
             "email":"john@example.com","password":"secret-password"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @Test
    void create_returns201WithLocationAndNoPassword() throws Exception {
        UUID id = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        when(userService.create(any(CreateUserRequest.class)))
                .thenReturn(new UserResponse(
                        id, "John", "Doe", "johndoe", "john@example.com", null, UserStatus.ACTIVE, now, now));

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/users/" + id)))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void everyResponseCarriesARequestId() throws Exception {
        when(userService.getById(any())).thenThrow(new UserNotFoundException(UUID.randomUUID()));
        when(userService.getAll(any())).thenReturn(Page.empty());

        // a generated id on success and on errors
        mockMvc.perform(get("/api/v1/users")).andExpect(status().isOk()).andExpect(header().exists("X-Request-Id"));
        mockMvc.perform(get("/api/v1/users/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(header().exists("X-Request-Id"));
        // a valid id sent by the client is returned unchanged
        mockMvc.perform(get("/api/v1/users").header("X-Request-Id", "client-req-1"))
                .andExpect(header().string("X-Request-Id", "client-req-1"));
    }

    @Test
    void getAll_returnsAPageInSpringDatasStableFormat() throws Exception {
        UUID id = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        UserResponse user =
                new UserResponse(id, "John", "Doe", "johndoe", "john@example.com", null, UserStatus.ACTIVE, now, now);
        when(userService.getAll(any()))
                .thenAnswer(inv -> new PageImpl<>(List.of(user), inv.getArgument(0, Pageable.class), 41));

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.content[0].password").doesNotExist())
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(41))
                .andExpect(jsonPath("$.page.totalPages").value(3));
    }

    @Test
    void getAll_defaultsToFirstPageOf20NewestFirst() throws Exception {
        when(userService.getAll(any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/users")).andExpect(status().isOk());

        verify(userService).getAll(PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @Test
    void getAll_passesPageSizeAndSortFromTheQuery() throws Exception {
        when(userService.getAll(any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/users?page=2&size=5&sort=username,asc&sort=email,desc"))
                .andExpect(status().isOk());

        verify(userService).getAll(PageRequest.of(2, 5, Sort.by(Sort.Order.asc("username"), Sort.Order.desc("email"))));
    }

    @Test
    void getAll_capsThePageSizeAt100() throws Exception {
        when(userService.getAll(any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/users?size=100")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users?size=101")).andExpect(status().isOk());

        ArgumentCaptor<Pageable> requested = ArgumentCaptor.forClass(Pageable.class);
        verify(userService, times(2)).getAll(requested.capture());
        assertThat(requested.getAllValues()).extracting(Pageable::getPageSize).containsExactly(100, 100);
    }

    @Test
    void getAll_returns400ForUnsupportedSortField() throws Exception {
        when(userService.getAll(any())).thenThrow(new UnsupportedSortException(List.of("createdAt", "username")));

        mockMvc.perform(get("/api/v1/users?sort=password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Sorting is supported only by: createdAt, username"))
                .andExpect(jsonPath("$.instance").value("/api/v1/users"));
    }

    @Test
    void create_returns400WithFieldErrorsWhenInvalid() throws Exception {
        String body = """
                {"firstName":"","lastName":"Doe","username":"jd",
                 "email":"not-an-email","password":"short"}
                """;

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.username").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").value("must be at least 8 characters long"))
                .andExpect(jsonPath("$.instance").value("/api/v1/users"));

        verifyNoInteractions(userService);
    }

    @Test
    void create_returns400ListingEveryMissingField() throws Exception {
        // Missing fields must reach validation, not break normalization in the DTO constructor
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.firstName").value("must not be blank"))
                .andExpect(jsonPath("$.errors.lastName").value("must not be blank"))
                .andExpect(jsonPath("$.errors.username").value("must not be blank"))
                .andExpect(jsonPath("$.errors.email").value("must not be blank"))
                .andExpect(jsonPath("$.errors.password").value("must not be blank"))
                .andExpect(jsonPath("$.errors.phoneNumber").doesNotExist());

        verifyNoInteractions(userService);
    }

    @Test
    void create_returns409WhenEmailTaken() throws Exception {
        when(userService.create(any())).thenThrow(new DuplicateEmailException());

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void create_returns400ForMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Malformed request body"))
                .andExpect(jsonPath("$.instance").value("/api/v1/users"));

        verifyNoInteractions(userService);
    }

    @Test
    void getById_returns404WhenMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(userService.getById(id)).thenThrow(new UserNotFoundException(id));

        mockMvc.perform(get("/api/v1/users/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("User not found with id: " + id))
                .andExpect(jsonPath("$.instance").value("/api/v1/users/" + id));
    }

    @Test
    void getById_returns400ForInvalidUuid() throws Exception {
        mockMvc.perform(get("/api/v1/users/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/api/v1/users/not-a-uuid"));

        verifyNoInteractions(userService);
    }

    @Test
    void unexpectedError_returns500WithoutInternalDetails() throws Exception {
        when(userService.getAll(any())).thenThrow(new IllegalStateException("db password is hunter2"));

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("hunter2"))));
    }

    @Test
    void create_returns400WhenPasswordExceeds72Bytes() throws Exception {
        // 40 characters, but 80 bytes in UTF-8: BCrypt would reject it with an exception
        String body = """
                {"firstName":"John","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","password":"%s"}
                """.formatted("ü".repeat(40));

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").value("must be at most 72 bytes long (UTF-8)"));

        verifyNoInteractions(userService);
    }

    @Test
    void create_returns400ForInvalidPhoneNumber() throws Exception {
        String body = """
                {"firstName":"John","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","password":"secret-password","phoneNumber":"12-34"}
                """;

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phoneNumber").exists());
    }

    @Test
    void update_returns400WithAllowedValuesForUnknownStatus() throws Exception {
        String body = """
                {"firstName":"John","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","status":"DELETED"}
                """;

        mockMvc.perform(put("/api/v1/users/{id}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.status").value("must be one of [ACTIVE, BLOCKED]"));

        verifyNoInteractions(userService);
    }

    @Test
    void databaseConstraintViolation_returns409WithoutDatabaseDetails() throws Exception {
        String databaseMessage =
                "duplicate key value violates unique constraint \"uk_users_email\" Key (email)=(john@example.com)";
        when(userService.create(any())).thenThrow(new DataIntegrityViolationException(databaseMessage));

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The request conflicts with existing data"));
    }
}
