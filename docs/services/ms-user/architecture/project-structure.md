# Project Structure

## Source tree

This is the complete set of source files in the repository (build output and IDE files
omitted).

```text
.
├── build.gradle                     Dependencies, Java 25 toolchain
├── settings.gradle                  rootProject.name = 'ms-user'
├── compose.yaml                     PostgreSQL for local development
├── .env.example                     Template for local environment variables
├── gradlew, gradlew.bat, gradle/    Gradle wrapper
└── src
    ├── main
    │   ├── java/com/commercex
    │   │   ├── MsUserApplication.java              Spring Boot entry point
    │   │   ├── common                              Shared, module-independent code
    │   │   │   ├── config
    │   │   │   │   └── PasswordEncoderConfig.java      BCrypt PasswordEncoder bean
    │   │   │   ├── exception
    │   │   │   │   ├── GlobalExceptionHandler.java     Turns exceptions into HTTP errors
    │   │   │   │   ├── NotFoundException.java          Base class → 404
    │   │   │   │   ├── ConflictException.java          Base class → 409
    │   │   │   │   └── BadRequestException.java        Base class → 400
    │   │   │   ├── validation
    │   │   │   │   ├── MaxBytes.java                   Constraint: max UTF-8 byte length
    │   │   │   │   └── MaxBytesValidator.java
    │   │   │   └── web
    │   │   │       └── RequestLoggingFilter.java       X-Request-Id + one log line per request
    │   │   └── user                                The user module
    │   │       ├── controller
    │   │       │   └── UserController.java             REST endpoints
    │   │       ├── service
    │   │       │   ├── UserService.java                Module API (interface)
    │   │       │   └── impl
    │   │       │       └── UserServiceImpl.java        Business rules, transactions
    │   │       ├── repository
    │   │       │   └── UserRepository.java             Spring Data JPA repository
    │   │       ├── entity
    │   │       │   ├── User.java                       JPA entity → table users
    │   │       │   └── UserStatus.java                 ACTIVE, BLOCKED
    │   │       ├── dto
    │   │       │   ├── request
    │   │       │   │   ├── CreateUserRequest.java      POST body (record)
    │   │       │   │   ├── UpdateUserRequest.java      PUT body (record)
    │   │       │   │   ├── InputNormalizer.java        trim / lower-case / blank → null
    │   │       │   │   └── UserFieldRules.java         Shared username / phone patterns
    │   │       │   └── response
    │   │       │       └── UserResponse.java           Response body (record)
    │   │       ├── mapper
    │   │       │   └── UserMapper.java                 DTO ⇄ entity conversion
    │   │       └── exception
    │   │           ├── UserNotFoundException.java      extends NotFoundException
    │   │           ├── DuplicateUsernameException.java extends ConflictException
    │   │           ├── DuplicateEmailException.java    extends ConflictException
    │   │           └── UnsupportedSortException.java   extends BadRequestException
    │   └── resources
    │       ├── application.yml
    │       └── db/changelog
    │           ├── db.changelog-master.yaml
    │           └── changes
    │               └── 001-create-users-table.yaml
    └── test/java/com/commercex
        ├── TestcontainersConfiguration.java        Throwaway PostgreSQL for tests
        ├── common
        │   ├── config/PasswordEncoderConfigTest.java       Unit tests (same package as the
        │   ├── exception/GlobalExceptionHandlerTest.java   class under test)
        │   ├── validation/MaxBytesValidatorTest.java
        │   └── web/RequestLoggingFilterTest.java
        └── user
            ├── dto/request/UserRequestNormalizationTest.java
            ├── dto/request/UserRequestValidationTest.java
            ├── entity/UserTest.java
            ├── mapper/UserMapperTest.java
            ├── service/UserServiceImplTest.java        Unit tests (repository mocked)
            ├── controller/UserControllerTest.java      Web-layer tests
            └── integration/UserApiIntegrationTest.java End-to-end tests
```

## Packages and their responsibilities

### `com.commercex` (root)

Contains only `MsUserApplication`, the `@SpringBootApplication` class. Because it sits in
the root package, Spring scans all sub-packages (`common`, `user`) for components.

### `common`: shared infrastructure

Code that is not specific to users and could be reused by other modules. It contains
**no business logic**.

| Package | Contents | Responsibility |
|---|---|---|
| `common.config` | `PasswordEncoderConfig` | Provides one `PasswordEncoder` bean (BCrypt, default strength 10). |
| `common.exception` | `GlobalExceptionHandler`, `NotFoundException`, `ConflictException`, `BadRequestException` | Central error handling and the three abstract base exceptions that map to `404`, `409` and `400`. |
| `common.validation` | `@MaxBytes`, `MaxBytesValidator` | A Bean Validation constraint that limits the UTF-8 **byte** length of a string. |
| `common.web` | `RequestLoggingFilter` | Servlet filter that runs first: sets the request id (`X-Request-Id` header, MDC `http.request.id`) and writes one log line per request ([ADR-020](../../../architecture/architecture-decisions.md#adr-020-request-ids-and-request-logging)). |

### `user`: the user module

Everything about users. The sub-packages follow the layers of the application:

| Package | Layer | Responsibility | May use |
|---|---|---|---|
| `controller` | Web | Map HTTP requests to service calls; trigger validation with `@Valid`; choose status codes and headers. | `service`, `dto` |
| `service` | Business | The module's public API (`UserService` interface). | `dto` |
| `service.impl` | Business | Business rules, password hashing, transactions. | `repository`, `mapper`, `entity`, `dto`, `exception` |
| `repository` | Persistence | Database access through Spring Data JPA. | `entity` |
| `entity` | Persistence | The JPA entity `User` and the `UserStatus` enum. | — |
| `dto.request` / `dto.response` | API contract | The JSON shapes the API accepts and returns. | `entity.UserStatus` |
| `mapper` | Conversion | Copy data between DTOs and the entity. | `dto`, `entity` |
| `exception` | Business | Exceptions for user-specific errors. | `common.exception` |

## Controller → Service → Repository flow

```mermaid
flowchart TB
    http["HTTP request (JSON)"] --> controller
    controller["UserController<br/>@Valid request DTO"] -->|"CreateUserRequest /<br/>UpdateUserRequest / UUID"| service
    service["UserServiceImpl<br/>@Transactional"] -->|"User entity"| repository["UserRepository"]
    repository --> db[("PostgreSQL")]
    service -->|"UserResponse"| controller
    controller --> response["HTTP response (JSON)"]
    service -. "uses" .-> mapper["UserMapper"]
    service -. "uses" .-> encoder["PasswordEncoder"]
```

1. **Controller** (`UserController`): Spring converts the JSON body into a request record.
   `@Valid` runs Bean Validation; if it fails, the service is never called.
2. **Service** (`UserServiceImpl`): runs inside a transaction, checks the business rules,
   converts DTOs with the mapper, hashes the password and calls the repository.
3. **Repository** (`UserRepository`): reads and writes `User` entities.
4. The service converts the result into a `UserResponse`, and the controller wraps it in a
   `ResponseEntity` with the right status code.

### Transactions

`UserServiceImpl` is annotated with `@Transactional(readOnly = true)` at class level, so
reading methods (`getAll`, `getById`) run in read-only transactions. Writing methods
(`create`, `update`, `delete`) override this with `@Transactional`. Each request therefore
uses exactly one transaction, and if anything fails, all its database changes are rolled
back.

`spring.jpa.open-in-view` is `false`: the database session closes when the service method
returns. The controller only ever receives DTOs, so it never needs the session.

### Repository methods

`UserRepository extends JpaRepository<User, UUID>`. Besides the inherited methods
(`save`, `findById`, `findAll(Pageable)`, `flush`, `delete`, ...), it declares:

| Method | Used by the service? | Purpose |
|---|---|---|
| `existsByUsername(String)` | yes (`create`) | Is the username taken? |
| `existsByEmail(String)` | yes (`create`) | Is the email taken? |
| `existsByUsernameAndIdNot(String, UUID)` | yes (`update`, only when the username changed) | Is the username taken by **another** user? |
| `existsByEmailAndIdNot(String, UUID)` | yes (`update`, only when the email changed) | Is the email taken by **another** user? |
| `findByUsername(String)` | no | Available for future use (e.g. login). |
| `findByEmail(String)` | no | Available for future use. |

## DTOs

DTOs (Data Transfer Objects) are the API contract. They are Java **records**: immutable and
without boilerplate.

| DTO | Used for | Notes |
|---|---|---|
| `CreateUserRequest` | `POST` body | Contains `password`. |
| `UpdateUserRequest` | `PUT` body | No `password`; adds the required `status`. |
| `UserResponse` | All successful responses | Has **no password field**, so the hash can never be serialized. |

**Input normalization.** The request records normalize their values in their constructors,
i.e. *before* validation runs (helpers in `InputNormalizer`):

| Field | Normalization |
|---|---|
| `firstName`, `lastName` | Leading/trailing whitespace removed |
| `username`, `email` | Whitespace removed **and lower-cased** (`Locale.ROOT`) |
| `phoneNumber` | Whitespace removed; a blank string becomes `null` |
| `password` | Unchanged (spaces are allowed and significant) |

This is why `"JohnDoe"` and `"johndoe"` are treated as the same username, and why the
username pattern only needs to allow lowercase letters. Validation rules per field are
listed in the [User API](../api/user-api.md#validation-rules).

## Mapper

`UserMapper` is a hand-written Spring `@Component` with three methods:

| Method | Direction | Notes |
|---|---|---|
| `toEntity(CreateUserRequest)` | DTO → new entity | Does **not** set `id`, `status`, timestamps (set by JPA callbacks) or `password` (set by the service after hashing). |
| `updateEntity(UpdateUserRequest, User)` | DTO → existing entity | Copies all editable fields including `status`. Never touches the password. |
| `toResponse(User)` | entity → DTO | Copies everything except the password. |

**Why hand-written and not MapStruct?** With nine fields the mapper is short, every mapping
decision is visible in plain Java, and there is no annotation processor to configure. Hashing
the password is deliberately *not* the mapper's job: it is a business rule and belongs in
the service.

## Entity

`User` maps to the `users` table. Notable decisions:

- **UUID primary key**, generated by Hibernate (`GenerationType.UUID`) when the entity is
  first saved.
- **Setters only where changes are allowed.** `id`, `createdAt` and `updatedAt` have no
  setters; they are managed by JPA and the `@PrePersist` / `@PreUpdate` callbacks.
- **No Lombok `@Data`, `@EqualsAndHashCode` or `@ToString`.** Generated equals/hashCode
  behave badly with a database-generated id, and a generated `toString` would print the
  password hash into logs.

Full column reference: [Database design](database-design.md).

## Exception handling architecture

```mermaid
flowchart LR
    NF["NotFoundException<br/>(common, abstract)"] --> UNF["UserNotFoundException"]
    CE["ConflictException<br/>(common, abstract)"] --> DU["DuplicateUsernameException"]
    CE --> DE["DuplicateEmailException"]
    UNF -. "handled as" .-> H404["404 Not Found"]
    DU -. "handled as" .-> H409["409 Conflict"]
    DE -. "handled as" .-> H409
```

Modules throw their own specific exceptions (`user.exception`), which extend generic base
classes in `common.exception`. The `GlobalExceptionHandler` only knows the base classes, so a
future module can add, say, a `ProductNotFoundException` without touching the handler.
Details: [Exception handling (internals)](../technical/exception-handling.md).

## Module boundaries

The `user` package is designed so it could later be moved into its own deployable unit
without changes to other code:

- Other code should depend only on the `UserService` interface and the DTOs, never on
  `UserRepository` or the `User` entity.
- `common` must not depend on `user`.

These are conventions; nothing in the build enforces them yet (no ArchUnit tests or
separate Gradle modules).
