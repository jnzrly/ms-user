package com.commercex.user.integration;

import com.commercex.TestcontainersConfiguration;
import com.commercex.user.entity.User;
import com.commercex.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end through every layer against a real PostgreSQL in Docker,
 * with the schema created by the real Liquibase changelogs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class UserApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    private String createUser(String username, String email) throws Exception {
        String body = """
                {"firstName":"John","lastName":"Doe","username":"%s",
                 "email":"%s","password":"secret-password","phoneNumber":"+994501234567"}
                """.formatted(username, email);
        String json = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    @Test
    void requestIdIsReturnedAndOnEveryLogLineOfTheRequest(CapturedOutput output) throws Exception {
        String body = """
                {"firstName":"John","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","password":"secret-password"}
                """;
        String json = mockMvc.perform(post("/api/v1/users")
                        .header("X-Request-Id", "it-req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Request-Id", "it-req-1"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.read(json, "$.id");

        // the business event is logged after the real commit, the request line after the response;
        // the console pattern puts the request id in front of both
        assertThat(output)
                .containsPattern("\\[it-req-1] .*User created: id=" + id)
                .containsPattern("\\[it-req-1] .*POST /api/v1/users -> 201 \\(")
                .doesNotContain("john@example.com");
    }

    @Test
    void fullCrudLifecycle() throws Exception {
        String id = createUser("johndoe", "John@Example.com");

        // Stored with a BCrypt hash, never the raw password; email normalized
        User stored = userRepository.findById(UUID.fromString(id)).orElseThrow();
        assertThat(stored.getPassword()).startsWith("$2").isNotEqualTo("secret-password");
        assertThat(passwordEncoder.matches("secret-password", stored.getPassword()))
                .isTrue();
        assertThat(stored.getEmail()).isEqualTo("john@example.com");

        mockMvc.perform(get("/api/v1/users/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("johndoe"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        String update = """
                {"firstName":"Johnny","lastName":"Doe","username":"johnny",
                 "email":"johnny@example.com","phoneNumber":null,"status":"BLOCKED"}
                """;
        mockMvc.perform(put("/api/v1/users/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("johnny"))
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.phoneNumber").doesNotExist());

        mockMvc.perform(delete("/api/v1/users/{id}", id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/users/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void listIsPagedAndNewestFirstByDefault() throws Exception {
        createUser("carol", "carol@example.com");
        createUser("alice", "alice@example.com");
        createUser("bob", "bob@example.com");

        mockMvc.perform(get("/api/v1/users?size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("bob"))
                .andExpect(jsonPath("$.content[1].username").value("alice"))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mockMvc.perform(get("/api/v1/users?size=2&page=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("carol"));
    }

    @Test
    void listCanBeSortedByAnAllowedFieldOnly() throws Exception {
        createUser("carol", "carol@example.com");
        createUser("alice", "alice@example.com");
        createUser("bob", "bob@example.com");

        mockMvc.perform(get("/api/v1/users?sort=username,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("alice"))
                .andExpect(jsonPath("$.content[1].username").value("bob"))
                .andExpect(jsonPath("$.content[2].username").value("carol"));

        mockMvc.perform(get("/api/v1/users?sort=password"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("Sorting is supported only by: createdAt, updatedAt, username, email"));
    }

    @Test
    void duplicateUsernameAndEmailAreRejected() throws Exception {
        createUser("johndoe", "john@example.com");

        String sameUsername = """
                {"firstName":"A","lastName":"B","username":"JohnDoe",
                 "email":"other@example.com","password":"secret-password"}
                """;
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sameUsername))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Username is already taken"));

        // Different case still counts as the same email
        String sameEmail = """
                {"firstName":"A","lastName":"B","username":"other",
                 "email":"JOHN@example.com","password":"secret-password"}
                """;
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sameEmail))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Email is already registered"));
    }

    @Test
    void updatingToAnotherUsersEmailIsRejected() throws Exception {
        createUser("first", "first@example.com");
        String secondId = createUser("second", "second@example.com");

        String update = """
                {"firstName":"A","lastName":"B","username":"second",
                 "email":"first@example.com","status":"ACTIVE"}
                """;
        mockMvc.perform(put("/api/v1/users/{id}", secondId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isConflict());
    }

    @Test
    void updateKeepingOwnUsernameAndEmailSucceeds() throws Exception {
        String id = createUser("johndoe", "john@example.com");

        String update = """
                {"firstName":"Johnny","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","phoneNumber":"","status":"ACTIVE"}
                """;
        mockMvc.perform(put("/api/v1/users/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Johnny"))
                .andExpect(jsonPath("$.phoneNumber").doesNotExist()); // "" clears the phone number
    }

    @Test
    void updatingUnknownUserReturns404() throws Exception {
        String update = """
                {"firstName":"A","lastName":"B","username":"someone",
                 "email":"someone@example.com","status":"ACTIVE"}
                """;
        mockMvc.perform(put("/api/v1/users/{id}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isNotFound());
    }

    @Test
    void timestampsAreStoredInUtc() throws Exception {
        String id = createUser("johndoe", "john@example.com");

        LocalDateTime createdAt =
                userRepository.findById(UUID.fromString(id)).orElseThrow().getCreatedAt();
        Duration offsetFromUtcNow =
                Duration.between(createdAt, LocalDateTime.now(ZoneOffset.UTC)).abs();
        assertThat(offsetFromUtcNow).isLessThan(Duration.ofMinutes(1));
    }

    @Test
    void updateRefreshesUpdatedAtInResponseAndKeepsCreatedAt() throws Exception {
        String id = createUser("johndoe", "john@example.com");
        User before = userRepository.findById(UUID.fromString(id)).orElseThrow();
        Thread.sleep(5); // make sure the clock has moved past createdAt

        String update = """
                {"firstName":"Johnny","lastName":"Doe","username":"johndoe",
                 "email":"john@example.com","status":"ACTIVE"}
                """;
        String json = mockMvc.perform(put("/api/v1/users/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(update))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // The response already carries the new timestamp (saveAndFlush runs @PreUpdate) ...
        LocalDateTime createdInResponse = LocalDateTime.parse(JsonPath.read(json, "$.createdAt"));
        LocalDateTime updatedInResponse = LocalDateTime.parse(JsonPath.read(json, "$.updatedAt"));
        assertThat(createdInResponse).isEqualTo(before.getCreatedAt());
        assertThat(updatedInResponse).isAfter(before.getUpdatedAt());

        // ... and it is exactly what was stored; createdAt never changes
        User after = userRepository.findById(UUID.fromString(id)).orElseThrow();
        assertThat(after.getUpdatedAt()).isEqualTo(updatedInResponse);
        assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
        assertThat(after.getLastName()).isEqualTo("Doe");
        assertThat(after.getFirstName()).isEqualTo("Johnny");
    }

    // The safety net behind the service's checks: if two requests race past them,
    // the database constraint still rejects the duplicate.
    @Test
    void databaseRejectsDuplicateEmailEvenWithoutServiceCheck() throws Exception {
        createUser("johndoe", "john@example.com");

        User duplicate = new User();
        duplicate.setFirstName("A");
        duplicate.setLastName("B");
        duplicate.setUsername("other");
        duplicate.setEmail("john@example.com");
        duplicate.setPassword("irrelevant-hash");

        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
