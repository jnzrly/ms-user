# Testing

## Overview

The project has **27 automated tests** in three layers. Each layer tests something different
and runs at a different speed.

```mermaid
flowchart BT
    unit["Unit tests — UserServiceImplTest (9)<br/>business rules, no Spring, no DB"]
    web["Web-layer tests — UserControllerTest (11)<br/>HTTP, JSON, validation, error format; service mocked"]
    it["Integration tests — UserApiIntegrationTest (7)<br/>full application + real PostgreSQL + Liquibase"]
    unit --> web --> it
```

| Test class | Type | Spring context | Database | What it proves |
|---|---|---|---|---|
| `user.service.UserServiceImplTest` | Unit | none | none (repository mocked) | Business rules in the service are correct |
| `user.controller.UserControllerTest` | Web slice (`@WebMvcTest`) | web layer only | none (service mocked with `@MockitoBean`) | Endpoints, status codes, validation and error JSON are correct |
| `user.integration.UserApiIntegrationTest` | Integration (`@SpringBootTest`) | full | real PostgreSQL 19 in Docker (Testcontainers) | Everything works together, including Liquibase, constraints and hashing |

**Libraries:** JUnit 6 (Jupiter), Mockito, AssertJ, Spring's MockMvc and JSONPath matchers,
Testcontainers 2 — all brought in by `spring-boot-starter-webmvc-test`,
`spring-boot-testcontainers` and the Testcontainers modules in `build.gradle`.

## Running tests

```bash
./gradlew test                  # all tests (Docker must be running)
./gradlew build                 # compile + all tests + package the jar
```

Run a single class or method:

```bash
./gradlew test --tests '*UserServiceImplTest'
./gradlew test --tests '*UserControllerTest.create_returns400WhenPasswordExceeds72Bytes'
```

Results:

- Console: `BUILD SUCCESSFUL` or the failing tests.
- HTML report: `build/reports/tests/test/index.html`.
- XML results (for CI): `build/test-results/test/`.

The unit and web-layer tests do not need Docker. Only `UserApiIntegrationTest` does; without
a running Docker daemon it fails (it is not skipped).

## Test configuration

### Database test environment

`src/test/java/com/commercex/TestcontainersConfiguration.java`:

```java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:19-alpine");
    }
}
```

- Testcontainers starts a **fresh, throwaway PostgreSQL 19** container (same image as
  `compose.yaml`) with random credentials and a random port.
- `@ServiceConnection` makes Spring Boot connect the datasource (and Liquibase) to that
  container, overriding the `DB_*` settings. Tests therefore need **no `.env`** and never
  touch your local development database.
- Liquibase runs the **real changelogs**, and Hibernate validates the entities against the
  result, so a broken migration fails the tests.
- The container is removed automatically when the tests finish.

Integration tests opt in with `@Import(TestcontainersConfiguration.class)`. Each test method
starts from an empty table (`@BeforeEach` calls `userRepository.deleteAll()`).

There is no `src/test/resources` and no test-specific `application.yml`; tests use the main
configuration plus the container connection.

## Tested scenarios

### `UserServiceImplTest` (unit, 9 tests)

The repository and `PasswordEncoder` are Mockito mocks; `UserMapper` is the real class.

| Test | Scenario |
|---|---|
| `create_hashesPasswordAndSaves` | Saved password is the encoder's hash; username and email are stored lower-case |
| `create_rejectsDuplicateUsername` | Throws `DuplicateUsernameException`; nothing is saved |
| `create_rejectsDuplicateEmail` | Throws `DuplicateEmailException`; nothing is saved |
| `getById_throwsWhenMissing` | Unknown id → `UserNotFoundException` with the id in the message |
| `update_appliesChangesAndKeepsPassword` | Fields and status are updated; the password hash is untouched |
| `update_rejectsUsernameTakenByAnotherUser` | Username of another user → `DuplicateUsernameException` |
| `update_rejectsEmailTakenByAnotherUser` | Email of another user → `DuplicateEmailException`; nothing saved |
| `update_throwsWhenMissing` | Unknown id → `UserNotFoundException`; nothing saved |
| `delete_throwsWhenMissing` | Unknown id → `UserNotFoundException`; nothing deleted |

### `UserControllerTest` (web slice, 11 tests)

| Test | Scenario |
|---|---|
| `create_returns201WithLocationAndNoPassword` | `201`, `Location` header, no `password` in the JSON |
| `create_returns400WithFieldErrorsWhenInvalid` | Several invalid fields → `400` with an `errors` entry per field; service not called |
| `create_returns400WhenPasswordExceeds72Bytes` | 40 × `ü` (80 bytes) → `400` on `password` |
| `create_returns400ForInvalidPhoneNumber` | Invalid phone format → `400` on `phoneNumber` |
| `create_returns400ForMalformedJson` | Broken JSON → `400 Malformed request body` |
| `create_returns409WhenEmailTaken` | `DuplicateEmailException` → `409` |
| `update_returns400WithAllowedValuesForUnknownStatus` | `"status":"DELETED"` → `400` listing `[ACTIVE, BLOCKED]` |
| `getById_returns404WhenMissing` | `404` with `detail` and `instance` |
| `getById_returns400ForInvalidUuid` | `/users/not-a-uuid` → `400` |
| `databaseConstraintViolation_returns409WithoutDatabaseDetails` | `DataIntegrityViolationException` → `409` with the generic message only |
| `unexpectedError_returns500WithoutInternalDetails` | Any other exception → `500` without its message |

### `UserApiIntegrationTest` (integration, 7 tests)

| Test | Scenario |
|---|---|
| `fullCrudLifecycle` | Create → stored password is a BCrypt hash that matches the original, email lower-cased → get → list → update (incl. `BLOCKED`, phone cleared) → delete → `404` |
| `duplicateUsernameAndEmailAreRejected` | Duplicate username (different case) and duplicate email (different case) → `409` with the exact messages |
| `updatingToAnotherUsersEmailIsRejected` | `PUT` with another user's email → `409` |
| `updateKeepingOwnUsernameAndEmailSucceeds` | `PUT` keeping own username/email → `200`; `""` phone becomes `null` |
| `updatingUnknownUserReturns404` | `PUT` on a random id → `404` |
| `timestampsAreStoredInUtc` | `createdAt` is within one minute of the current UTC time |
| `databaseRejectsDuplicateEmailEvenWithoutServiceCheck` | Saving a duplicate email directly through the repository → `DataIntegrityViolationException` (the unique constraint works) |

Starting the full application context in these tests also proves that the application
**boots**: Liquibase migrations run and Hibernate's schema validation passes.

## Coverage by feature

| Feature | Unit | Web | Integration |
|---|---|---|---|
| Create user | ✔ | ✔ | ✔ |
| List users | — | — | ✔ |
| Get user | ✔ | ✔ | ✔ |
| Update user | ✔ | ✔ | ✔ |
| Delete user | ✔ | — | ✔ |
| Password hashing | ✔ (mocked encoder) | — | ✔ (real BCrypt) |
| Uniqueness (service check) | ✔ | ✔ | ✔ |
| Uniqueness (database constraint) | — | ✔ (handler) | ✔ (constraint) |
| Input normalization | ✔ | — | ✔ |
| Validation messages | — | ✔ | — |
| Error format / no internal details | — | ✔ | partly |
| Liquibase migrations + schema validation | — | — | ✔ |

No code-coverage tool (such as JaCoCo) is configured, so there is no coverage percentage.

## Known testing limitations

| Limitation | Effect |
|---|---|
| No code-coverage measurement | Untested code is not reported automatically. |
| Integration tests require Docker | Without Docker, `./gradlew test` and `./gradlew build` fail. |
| No real concurrency test | The "two identical requests at the same moment" case is covered in two halves (constraint test + handler test), not by actually sending parallel requests. |
| Liquibase rollback is not tested automatically | The rollback of changeset 001 was verified manually once. |
| Some error paths only tested manually | `405`, `406`, `415`, unknown path, empty body, `Accept-Language` messages and database-unavailable `500` are not covered by automated tests. |
| `GET /api/v1/users` only tested in the integration test | No slice test for the list endpoint. |
| `DELETE` success not in the web-layer tests | Covered by the integration test only. |
| No tests for `UserMapper` or `InputNormalizer` on their own | They are covered indirectly through the service and integration tests. |
| No architecture tests | Module boundaries (e.g. "only use `UserService` from outside the module") are not checked automatically. |
| No performance or load tests | Behaviour with many users (e.g. the unpaginated list) is untested. |
