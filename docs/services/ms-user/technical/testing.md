# Testing

## Overview

The project has **158 automated tests** (counting each parameterized case) in four layers.
Each layer tests something different and runs at a different speed.

```mermaid
flowchart BT
    comp["Component unit tests (98)<br/>DTO normalization + validation, mapper, entity,<br/>exception handler, validator, config, request filter — no Spring, no DB"]
    unit["Service unit tests — UserServiceImplTest (31)<br/>business rules, repository mocked"]
    web["Web-layer tests — UserControllerTest (18)<br/>HTTP, JSON, validation, error format; service mocked"]
    it["Integration tests — UserApiIntegrationTest (11)<br/>full application + real PostgreSQL + Liquibase"]
    comp --> unit --> web --> it
```

| Test class | Type | Spring context | Database | What it proves |
|---|---|---|---|---|
| `common.config.PasswordEncoderConfigTest` | Unit | none | none | The encoder is BCrypt (cost 10), salts every hash, matches only the original |
| `common.exception.GlobalExceptionHandlerTest` | Unit | none | none | Log contents, parser-error branches and `instance` handling that HTTP tests cannot observe |
| `common.validation.MaxBytesValidatorTest` | Unit (real Bean Validation) | none | none | `@MaxBytes` counts UTF-8 bytes, exactly at the limit is valid, `null` is valid, the length shortcuts decide correctly |
| `common.web.RequestLoggingFilterTest` | Unit (mock servlet objects) | none | none | Request id is generated or accepted, unsafe ids are replaced, MDC is set and cleared, the request line has no query string and no control characters |
| `user.dto.request.UserRequestNormalizationTest` | Unit | none | none | Trim / lower-case / blank → `null`; password untouched; `null` safe; locale-independent |
| `user.dto.request.UserRequestValidationTest` | Unit (real Bean Validation) | none | none | Every field rule on both sides of its limit, with exact messages |
| `user.entity.UserTest` | Unit | none | none | `@PrePersist` / `@PreUpdate`: UTC, microseconds, default status |
| `user.mapper.UserMapperTest` | Unit | none | none | Every field is mapped to the right place; the password never is |
| `user.service.UserServiceImplTest` | Unit | none | none (repository mocked) | Business rules in the service |
| `user.controller.UserControllerTest` | Web slice (`@WebMvcTest`) | web layer only | none (service mocked with `@MockitoBean`) | Endpoints, status codes, validation and error JSON |
| `user.integration.UserApiIntegrationTest` | Integration (`@SpringBootTest`) | full | real PostgreSQL 19 in Docker (Testcontainers) | Everything works together, including Liquibase, constraints and hashing |

Test packages mirror the production packages, so each test sits next to (in the same
package as) the class it tests. That also lets tests call package-private or protected
members directly, e.g. the entity callbacks and the exception handler's overrides.

**Libraries:** JUnit 6 (Jupiter, including parameterized tests), Mockito, AssertJ, Spring's
MockMvc and JSONPath matchers, Spring Boot's `OutputCaptureExtension`, Hibernate Validator,
Testcontainers 2 — all brought in by `spring-boot-starter-webmvc-test`,
`spring-boot-starter-validation`, `spring-boot-testcontainers` and the Testcontainers
modules in `build.gradle`.

## Running tests

```bash
./gradlew test                  # all tests (Docker must be running)
./gradlew build                 # compile + all tests + coverage (>= 80 %) + Checkstyle/Spotless/license checks + jar
./gradlew test jacocoTestReport # coverage report: build/reports/jacoco/test/html/index.html
```

Run a single class or method:

```bash
./gradlew test --tests '*UserServiceImplTest'
./gradlew test --tests '*UserControllerTest.create_returns400WhenPasswordExceeds72Bytes'
./gradlew test --tests 'com.commercex.user.dto.*'     # one package
```

Results:

- Console: `BUILD SUCCESSFUL` or the failing tests.
- HTML report: `build/reports/tests/test/index.html`.
- XML results (for CI): `build/test-results/test/`.

Only `UserApiIntegrationTest` needs Docker; everything else runs in a few seconds without it.
Without a running Docker daemon the integration test fails (it is not skipped).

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
- Tests never write the ECS log file: the `test` task in `build.gradle` sets `LOG_FILE` to
  an empty value, which overrides `.env`, so test runs do not show up in Kibana (see
  [Configuration](configuration.md#logging-and-the-elk-stack)).

Integration tests opt in with `@Import(TestcontainersConfiguration.class)`. Each test method
starts from an empty table (`@BeforeEach` calls `userRepository.deleteAll()`).

There is no `src/test/resources` and no test-specific `application.yml`; tests use the main
configuration plus the container connection.

## How the tests are made mutation-sensitive

A test suite can execute every line and still miss bugs, if it never checks the result
closely enough. **Mutation testing** measures this: a tool makes small changes to the
production code (a "mutant": `<=` becomes `<`, a setter call is removed, a condition is
forced to `true`, a return value becomes `null`) and runs the tests. If no test fails, the
mutant **survived**: that change — a realistic bug — would go unnoticed.

The tests follow a few rules that make them fail on such changes:

| Technique | Example in `ms-user` | Catches |
|---|---|---|
| Test **both sides of every limit** | username 50 ✔ / 51 ✘; password 72 bytes ✔ / 73 ✘; phone 7 ✔ / 6 ✘ digits | `<` vs `<=`, a changed limit |
| Use **multi-byte input** where a limit is in bytes | 36 × `ü` (72 bytes) ✔, 37 × `ü` ✘ | counting characters instead of bytes |
| Give **every field a distinct value** | mapper tests use different values for first/last name, username, email, … | missing or swapped mappings (`firstName` written to `lastName`) |
| Compare **whole objects** where possible | `toResponse` is compared with a complete `UserResponse` | any single wrong field |
| Test **`null` and blank input explicitly** | `new CreateUserRequest(null, …)`, `"   "` phone | removed `null` checks (NPE instead of a validation error) |
| Assert **exact messages**, not just "an error exists" | `"must be at most 72 bytes long (UTF-8)"` | wrong constraint firing, changed wording |
| Assert **side effects and their absence** | `verifyNoInteractions(passwordEncoder)` after a rejected request; `verify(repository).delete(user)` | skipped or extra calls |
| Assert **what is logged** (and what is not) | constraint name is logged, the email value is not (`OutputCaptureExtension`) | lost diagnostics, personal data in logs |
| Test **the else-branch of defensive code** | non-enum `InvalidFormatException`, unknown target type, non-servlet request | conditions forced to `true` |
| Pin **environment-dependent behaviour** | lower-casing under a Turkish default locale | `toLowerCase()` without `Locale.ROOT` |

### Measured result

Mutation testing was run with [PIT](https://pitest.org) (`STRONGER` mutator group) on all
production classes except `MsUserApplication`:

| | Mutants | Killed | Survived | Mutation score |
|---|---|---|---|---|
| Before (27 tests) | 90 | 71 | 19 | 79 % |
| After (121 tests) | 90 | **90** | **0** | **100 %** |
| Pagination and optimizations (156 tests, 2026-12-08) | 122 | **119** | **3** (equivalent) | **98 %** (100 % of the non-equivalent mutants) |

The 19 survivors before were: `MaxBytesValidator` (exact limit, `null`), `InputNormalizer`
(`null` input), `User.onCreate` (preset status overwritten), `UserMapper` (phone number, last
name, email unmapped), `PasswordEncoderConfig` (`null` bean) and `GlobalExceptionHandler`
(logged constraint name, non-enum parse errors, `instance` handling).

The 3 survivors now are **equivalent mutants** in `MaxBytesValidator`'s length shortcuts
(removing either shortcut, or `chars * 3 <= max` → `<`): the value is then encoded and
gets the same result, so no test can tell the difference. They are accepted as the price of
the shortcut. The fourth survivor of that run, the request duration in
`RequestLoggingFilter` (`end - start` → `end + start`), is now killed: the request-log test
checks that the duration is a few digits of milliseconds.

### Running PIT yourself

PIT is **not** part of the build (adding it is a project decision, see
[Testing standards](../../../standards/testing-standards.md#9-not-yet-standardized)). It can be
run without changing `build.gradle` through a Gradle init script. Save this outside the
repository, e.g. as `~/pitest.init.gradle`:

```groovy
initscript {
    repositories { gradlePluginPortal() }
    dependencies { classpath 'info.solidsoft.gradle.pitest:gradle-pitest-plugin:1.19.0' }
}
rootProject {
    afterEvaluate { p ->
        p.pluginManager.apply(info.solidsoft.gradle.pitest.PitestPlugin)
        p.extensions.configure('pitest') { ext ->
            ext.pitestVersion = '1.30.2'
            ext.junit5PluginVersion = '1.2.3'
            ext.targetClasses = ['com.commercex.*']
            ext.excludedClasses = ['com.commercex.MsUserApplication']
            ext.mutators = ['STRONGER']
            ext.threads = 4
            ext.outputFormats = ['XML', 'HTML']
            ext.timestampedReports = false
        }
    }
}
```

```bash
./gradlew -I ~/pitest.init.gradle pitest      # about 2 minutes; Docker must be running
```

The report is written to `build/reports/pitest/index.html`: each survived mutant is shown in
red on the source line it changed.

## Tested scenarios

### Component unit tests

| Test class | Scenarios |
|---|---|
| `PasswordEncoderConfigTest` (3) | Hash starts with `$2a$10$`, is 60 characters and does not contain the password; matches only the exact password; two hashes of the same password differ |
| `MaxBytesValidatorTest` (14) | 0 and exactly 4 bytes valid (ASCII, `ü`, `€`); 5 bytes invalid, including short-in-characters values; `null` valid; exact message; around the length shortcuts (1 char always ≤ 3 bytes, more chars than bytes always too long): `a`, `€`, `ab` and a surrogate pair `😀` (2 chars, 4 bytes) valid, `€€` and `a😀` invalid |
| `UserRequestNormalizationTest` (7) | Names trimmed, username/email trimmed and lower-cased, phone trimmed, blank phone → `null`; password never changed; all-`null` input stays `null` (no exception) for both DTOs; status kept; Turkish locale still gives `tim`, not `tım` |
| `UserRequestValidationTest` (45) | Valid requests pass; every missing required field is reported; names 50 ✔ / 51 ✘ (after trimming), whitespace-only ✘; username 3 and 50 ✔, 2 and 51 ✘, allowed/forbidden characters, readable pattern message; email 100 ✔ / 101 ✘, malformed ✘; password 7 ✘ (exact message), 8 and 72 ✔, 73 bytes ✘, 36 × `ü` ✔ / 37 × `ü` ✘, blank ✘; phone missing/blank/7/15 digits (with and without `+`) ✔, 6/16 digits and other formats ✘ with exact message; update requires every field except phone and applies the same field rules |
| `UserTest` (5) | `onCreate`: both timestamps equal, UTC, truncated to microseconds; status defaults to `ACTIVE` but a preset `BLOCKED` is kept; `onUpdate`: refreshes `updatedAt` (UTC, microseconds), keeps `createdAt` |
| `UserMapperTest` (5) | `toEntity` copies all five fields and leaves password, id, status and timestamps unset; `updateEntity` overwrites all six editable fields, clears the phone with `null`, keeps password, id and `createdAt`; `toResponse` equals the expected complete `UserResponse` |
| `RequestLoggingFilterTest` (8) | No header → UUID; valid client id kept; 64 characters ✔ / 65 ✘, line breaks and spaces replaced; MDC holds the id inside the chain and is empty afterwards; `POST /api/v1/users -> 201` logged without the query string; the duration is a few digits of ms; a CR/LF in the path is logged as `_` (no forged line); `sanitizeForLog` replaces each run of control characters, keeps other text (also `ü`), `null` → empty; chain throws → `-> 500` logged and MDC cleared |
| `GlobalExceptionHandlerTest` (11) | Constraint violation: `409`, generic detail, `instance`, constraint name logged, email **not** logged, `'unknown'` when no constraint is known; unreadable body: enum value → field name and allowed values (also for a nested path `account.status`), non-enum invalid value / unknown target type / broken JSON → `Malformed request body`; `handleExceptionInternal` adds the path as `instance`, keeps an existing one, skips non-servlet requests, leaves non-`ProblemDetail` bodies alone |

### `UserServiceImplTest` (unit, 31 tests)

The repository and `PasswordEncoder` are Mockito mocks; `UserMapper` is the real class.

| Test | Scenario |
|---|---|
| `create_hashesPasswordAndSaves` | Saved password is the encoder's hash; username and email are stored lower-case |
| `create_rejectsDuplicateUsername` | Throws `DuplicateUsernameException`; nothing is saved |
| `create_rejectsDuplicateEmail` | Throws `DuplicateEmailException`; nothing is saved |
| `create_doesNotHashPasswordWhenRequestIsRejected` | Duplicate → the (slow) encoder is never called |
| `create_returnsWhatTheDatabaseSaved` | The response comes from the entity returned by `save` (with its generated id) |
| `getAll_mapsEveryUserOfThePage` | The users of the repository page are mapped in order; page number, size and total are kept |
| `getAll_addsIdAsLastSortKeySoPagesAreStable` | The repository is queried with the requested page and sort plus `id` ascending as the last key |
| `getAll_acceptsEverySortableField` (4) | `createdAt`, `updatedAt`, `username`, `email` are accepted |
| `getAll_rejectsFieldsThatAreNotSortable` (5) | `password`, `id`, `phoneNumber`, `createdat` (wrong case), `unknown` → `UnsupportedSortException` with the exact message, also when listed after a valid field; the repository is not called |
| `getById_returnsTheUser` | Found user is returned |
| `getById_throwsWhenMissing` | Unknown id → `UserNotFoundException` with the id in the message |
| `update_appliesChangesAndKeepsPassword` | Fields and status are updated; the password hash is untouched |
| `update_checksUniquenessAgainstOtherUsersOnly` | Uses the `…AndIdNot` queries with the user's id, never the plain `existsBy…` |
| `update_rejectsUsernameTakenByAnotherUser` | Username of another user → `DuplicateUsernameException` |
| `update_rejectsEmailTakenByAnotherUser` | Email of another user → `DuplicateEmailException`; nothing flushed |
| `update_skipsUniquenessQueriesWhenUsernameAndEmailAreUnchanged` | Same username and email as stored → neither `…AndIdNot` query runs |
| `update_checksOnlyTheEmailWhenOnlyTheEmailChanged` | Only the email query runs |
| `update_checksOnlyTheUsernameWhenOnlyTheUsernameChanged` | Only the username query runs |
| `update_flushesWithoutSavingTheManagedUser` | `flush()` is called; neither `save` nor `saveAndFlush` |
| `update_throwsWhenMissing` | Unknown id → `UserNotFoundException`; nothing flushed |
| `delete_removesTheFoundUser` | The found entity is passed to `delete` |
| `delete_throwsWhenMissing` | Unknown id → `UserNotFoundException`; nothing deleted |
| `changesAreLoggedWithTheIdButNoPersonalData` | Create, update and delete log the user id (and the new status); email, username, phone and password never appear |
| `changesAreLoggedOnlyAfterTheTransactionCommitted` | With an active transaction the delete is logged only after `afterCommit` |

### `UserControllerTest` (web slice, 18 tests)

| Test | Scenario |
|---|---|
| `create_returns201WithLocationAndNoPassword` | `201`, `Location` header, no `password` in the JSON |
| `create_returns400WithFieldErrorsWhenInvalid` | Several invalid fields → `400` with an `errors` entry per field and `instance`; service not called |
| `create_returns400ListingEveryMissingField` | `{}` → `400` with `must not be blank` for all five required fields, none for `phoneNumber`; service not called |
| `create_returns400WhenPasswordExceeds72Bytes` | 40 × `ü` (80 bytes) → `400` on `password` |
| `create_returns400ForInvalidPhoneNumber` | Invalid phone format → `400` on `phoneNumber` |
| `create_returns400ForMalformedJson` | Broken JSON → `400 Malformed request body` with `instance`; service not called |
| `create_returns409WhenEmailTaken` | `DuplicateEmailException` → `409` |
| `update_returns400WithAllowedValuesForUnknownStatus` | `"status":"DELETED"` → `400` listing `[ACTIVE, BLOCKED]` |
| `getById_returns404WhenMissing` | `404` with `detail` and `instance` |
| `getById_returns400ForInvalidUuid` | `/users/not-a-uuid` → `400` with `status` and `instance`; service not called |
| `databaseConstraintViolation_returns409WithoutDatabaseDetails` | `DataIntegrityViolationException` → `409` with the generic message only |
| `getAll_returnsAPageInSpringDatasStableFormat` | `content` with the users (no `password`) and `page.size`, `number`, `totalElements`, `totalPages` |
| `getAll_defaultsToFirstPageOf20NewestFirst` | No parameters → the service gets page 0, size 20, `createdAt` descending |
| `getAll_passesPageSizeAndSortFromTheQuery` | `page`, `size` and two `sort` parameters reach the service unchanged |
| `getAll_capsThePageSizeAt100` | `size=100` and `size=101` both reach the service as 100 |
| `getAll_returns400ForUnsupportedSortField` | `UnsupportedSortException` → `400` with `detail` and `instance` |
| `everyResponseCarriesARequestId` | `X-Request-Id` on `200` and `404` responses; a valid client id is returned unchanged |
| `unexpectedError_returns500WithoutInternalDetails` | Any other exception → `500`; the exception message appears nowhere in the body |

### `UserApiIntegrationTest` (integration, 11 tests)

| Test | Scenario |
|---|---|
| `requestIdIsReturnedAndOnEveryLogLineOfTheRequest` | `X-Request-Id: it-req-1` is returned; the console shows `[it-req-1]` in front of both the after-commit `User created` line and the request line; the email is not logged |
| `fullCrudLifecycle` | Create → stored password is a BCrypt hash that matches the original, email lower-cased → get → list → update (incl. `BLOCKED`, phone cleared) → delete → `404` |
| `listIsPagedAndNewestFirstByDefault` | Three users, `size=2` → the two newest, `page` metadata (size 2, number 0, 3 total, 2 pages); `page=1` → the oldest |
| `listCanBeSortedByAnAllowedFieldOnly` | `sort=username,asc` → alphabetical; `sort=password` → `400` with the exact message |
| `duplicateUsernameAndEmailAreRejected` | Duplicate username (different case) and duplicate email (different case) → `409` with the exact messages |
| `updatingToAnotherUsersEmailIsRejected` | `PUT` with another user's email → `409` |
| `updateKeepingOwnUsernameAndEmailSucceeds` | `PUT` keeping own username/email → `200`; `""` phone becomes `null` |
| `updateRefreshesUpdatedAtInResponseAndKeepsCreatedAt` | The `PUT` response already has the new `updatedAt` (thanks to `flush()`), it equals the stored value, and `createdAt` is unchanged |
| `updatingUnknownUserReturns404` | `PUT` on a random id → `404` |
| `timestampsAreStoredInUtc` | `createdAt` is within one minute of the current UTC time |
| `databaseRejectsDuplicateEmailEvenWithoutServiceCheck` | Saving a duplicate email directly through the repository → `DataIntegrityViolationException` (the unique constraint works) |

Starting the full application context in these tests also proves that the application
**boots**: Liquibase migrations run and Hibernate's schema validation passes.

## Coverage by feature

| Feature | Component | Service | Web | Integration |
|---|---|---|---|---|
| Create user | ✔ (mapper) | ✔ | ✔ | ✔ |
| List users (paging, sorting) | ✔ (mapper) | ✔ | ✔ | ✔ |
| Get user | ✔ (mapper) | ✔ | ✔ | ✔ |
| Update user | ✔ (mapper) | ✔ | ✔ | ✔ |
| Delete user | — | ✔ | — | ✔ |
| Password hashing | ✔ (real BCrypt) | ✔ (mocked encoder) | — | ✔ (real BCrypt) |
| Uniqueness (service check) | — | ✔ | ✔ | ✔ |
| Uniqueness (database constraint) | ✔ (handler, logging) | — | ✔ (handler) | ✔ (constraint) |
| Input normalization | ✔ | ✔ | ✔ | ✔ |
| Validation rules and messages | ✔ (all limits) | — | ✔ | — |
| Timestamps / default status | ✔ (entity) | — | — | ✔ |
| Error format / no internal details | ✔ | — | ✔ | partly |
| Liquibase migrations + schema validation | — | — | — | ✔ |
| Request id, request log, change log | ✔ (filter) | ✔ (change log, after commit) | ✔ (header) | ✔ (header, log lines) |

Line coverage of the mutated production classes (measured by PIT) is 195 of 196 lines; the
JaCoCo report of the build shows 206 of 208 lines for all production classes.

## Known testing limitations

| Limitation | Effect |
|---|---|
| Mutation testing is not part of the build | The score is a snapshot; it is not re-checked automatically. Run PIT (see above) after larger changes. |
| Integration tests require Docker | Without Docker, `./gradlew test` and `./gradlew build` fail. |
| No real concurrency test | The "two identical requests at the same moment" case is covered in two halves (constraint test + handler test), not by actually sending parallel requests. |
| Liquibase rollback is not tested automatically | The rollback of changeset 001 was verified manually once. |
| Some error paths only tested manually | `405`, `406`, `415`, unknown path, empty body, `Accept-Language` messages and database-unavailable `500` are not covered by automated HTTP tests. |
| `DELETE` success not in the web-layer tests | Covered by the service unit tests and the integration test. |
| Timing in two tests | `UserTest` and the update integration test compare with the current clock (with a margin of seconds; the integration test sleeps 5 ms), because the entity has no injectable clock. |
| No architecture tests | Module boundaries (e.g. "only use `UserService` from outside the module") are not checked automatically. |
| No performance or load tests | Behaviour with many users (e.g. deep pages, sorting without an index on `created_at`) is untested. |
