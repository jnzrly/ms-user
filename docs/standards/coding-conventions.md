# Coding Conventions

Java and Spring Boot conventions for all CommerceX services. Status labels are explained in
[Engineering standards](engineering-standards.md#status-labels). The reference
implementation is [`ms-user`](../services/ms-user/architecture/project-structure.md).

## 1. Java

| Rule | Status |
|---|---|
| Java **25**, via the Gradle toolchain. | **Standard** (ADR-002) |
| Use records for immutable data carriers (DTOs). | **Proposed** (ADR-015) |
| Use `final` fields for injected dependencies. | **Standard** (follows from constructor injection) |
| Prefer `Optional` return values for "may not exist" lookups (as Spring Data does: `findById`), and turn an empty result into a domain exception in the service (`orElseThrow(() -> new UserNotFoundException(id))`). | **Proposed** |
| Use `Locale.ROOT` for case conversion of identifiers (`toLowerCase(Locale.ROOT)`), so results do not depend on the server's language (e.g. Turkish `I`). | **Standard** (ADR-007) |
| Use `java.time` types; no `java.util.Date`. | **Proposed** |
| Use of `var` | **Not yet standardized** (`ms-user` does not use it) |
| Code is formatted with Spotless (Palantir Java Format: 4-space indentation, 120 columns; IntelliJ import order; LF). Run `./gradlew spotlessApply` before committing; CI only checks. | **Standard** (ADR-021); formatter choice **Proposed** |
| Checkstyle (`config/checkstyle/checkstyle.xml`) enforces naming, imports (no unused, duplicate or wildcard imports), braces and common coding mistakes; any violation fails the build. | **Standard** (ADR-021); rule set **Proposed** |

Details: [Git, CI/CD and quality standards](git-and-ci-standards.md#4-build-and-code-quality).

### Comments

| Rule | Status |
|---|---|
| Comments explain **why** (a decision, a trap), not what the code obviously does. | **Proposed** |
| Class-level Javadoc for classes whose purpose or design is not obvious (entity, global handler, config). | **Proposed** |

## 2. Spring Boot

| Rule | Status |
|---|---|
| One `@SpringBootApplication` class named `Ms<Domain>Application` in the root package, so component scanning covers all sub-packages. | **Proposed** (ADR-018) |
| Stereotype annotations: `@RestController` for controllers, `@Service` for service implementations, `@Component` for mappers, `@Configuration` + `@Bean` for infrastructure beans. Repositories are Spring Data interfaces without `@Repository`. | **Proposed** (as in `ms-user`) |
| Infrastructure beans (e.g. `PasswordEncoder`) are declared in `common.config` configuration classes. | **Proposed** |
| `@Transactional` only on service implementations (see [database standards](database-standards.md#8-transactions)). | **Standard** (*Phase 1 brief*: business logic and transactions in the service layer) |
| No `@Autowired` on fields or setters. | **Standard** (*Phase 1 brief*) |

## 3. Dependency injection

**Standard** (*Phase 1 brief*): constructor injection only.

The idiom used in `ms-user`:

```java
@Service
@RequiredArgsConstructor        // Lombok generates the constructor for final fields
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    ...
}
```

Why: dependencies are explicit and immutable, the class cannot exist half-initialized, and
unit tests can create it with `new` and mocks — no Spring context needed (see
`UserServiceImplTest`).

## 4. Package structure

**Standard** (ADR-003) for the layers; **Proposed** (ADR-018) for the root package.

```text
com.commercex
├── Ms<Domain>Application.java
├── common
│   ├── config          infrastructure beans
│   ├── exception       base exceptions + GlobalExceptionHandler
│   ├── web             servlet filters, e.g. request id + request log (ADR-020)
│   └── validation      custom Bean Validation constraints (only if needed)
└── <domain>
    ├── controller
    ├── service
    │   └── impl
    ├── repository
    ├── entity          entities and their enums
    ├── dto
    │   ├── request
    │   └── response
    ├── mapper
    └── exception
```

| Rule | Status |
|---|---|
| Create sub-packages only when they have content (no empty packages). | **Proposed** — the Phase 1 brief listed `common.response`; it was not created because nothing belongs there (see [Open questions](../architecture/architecture-decisions.md#open-questions)). |
| Enums that are part of an entity live in the `entity` package (`UserStatus`). | **Proposed** |
| Package-private helpers stay in the package that uses them (`dto.request.InputNormalizer`). | **Proposed** |
| `common` never depends on a domain package. | **Standard** (ADR-003) |
| Dependency direction: `controller → service → repository`; `service → mapper, entity, dto, exception`; `controller → dto` only. | **Standard** (ADR-003) |

## 5. Layer responsibilities

| Layer | Does | Does not |
|---|---|---|
| Controller | Map HTTP to service calls; `@Valid`; choose status codes and headers (`Location`). | Business rules, repository access, entity handling, try/catch for errors. |
| Service (interface) | Define the domain's operations in terms of DTOs. | Expose entities. |
| Service (impl) | Business rules, uniqueness checks, hashing, transactions, throwing domain exceptions. | HTTP concerns (status codes, headers). |
| Repository | Data access (Spring Data derived queries). | Business logic. |
| Mapper | Copy fields between DTOs and entities. | Validation, hashing, database calls. |
| Entity | Persistent state, JPA mapping, lifecycle callbacks (timestamps, defaults). | Being returned from the API. |

## 6. Naming conventions

| Element | Pattern | Example (`ms-user`) | Status |
|---|---|---|---|
| Service | `ms-<domain>` | `ms-user` | **Standard** |
| Application class | `Ms<Domain>Application` | `MsUserApplication` | **Proposed** |
| Controller | `<Domain>Controller` | `UserController` | **Proposed** |
| Service interface / impl | `<Domain>Service` / `<Domain>ServiceImpl` | `UserService` / `UserServiceImpl` | **Standard** (*Phase 1 brief*) |
| Repository | `<Entity>Repository` | `UserRepository` | **Standard** (*Phase 1 brief*) |
| Entity | Singular noun | `User` | **Proposed** |
| Mapper | `<Entity>Mapper` | `UserMapper` | **Standard** (*Phase 1 brief*) |
| Request DTOs | `Create<Entity>Request`, `Update<Entity>Request` | `CreateUserRequest` | **Standard** (*Phase 1 brief*) |
| Response DTO | `<Entity>Response` | `UserResponse` | **Standard** (*Phase 1 brief*) |
| Not-found exception | `<Entity>NotFoundException` | `UserNotFoundException` | **Proposed** |
| Duplicate exception | `Duplicate<Field>Exception` | `DuplicateEmailException` | **Proposed** |
| Configuration class | `<Purpose>Config` | `PasswordEncoderConfig` | **Proposed** |
| Constraint annotation / validator | `<Rule>` / `<Rule>Validator` | `MaxBytes` / `MaxBytesValidator` | **Proposed** |
| Controller methods | `create`, `getAll`, `getById`, `update`, `delete` | | **Proposed** |
| Service methods | same verbs as the controller | | **Proposed** |
| Repository methods | Spring Data derived names: `findBy…`, `existsBy…`, `existsBy…AndIdNot` | `existsByEmailAndIdNot` | **Proposed** |
| Constants | `UPPER_SNAKE_CASE` | | **Proposed** |

## 7. Lombok

**Standard** (*Phase 1 brief*): use Lombok where it genuinely reduces boilerplate.

| Annotation | Use | Status |
|---|---|---|
| `@RequiredArgsConstructor` | Constructor injection in controllers and services | **Proposed** |
| `@Slf4j` | Loggers | **Proposed** |
| `@Getter` on entities | Read access to all fields | **Proposed** |
| `@Setter` **on individual entity fields** | Only fields that business code may change (not `id`, not audit timestamps) | **Proposed** |
| `@NoArgsConstructor` on entities | Required by JPA | **Proposed** |
| `@Data`, `@EqualsAndHashCode`, `@ToString` on entities | **Never.** Generated equals/hashCode break with generated ids; generated `toString` can print passwords and trigger lazy loading. | **Standard** (security rule: never log passwords) |
| `@Builder`, `@AllArgsConstructor` on entities | Not used; let JPA and the mapper construct entities. | **Proposed** |
| Lombok on records | Not needed. | **Proposed** |

## 8. Configuration management

Configuration rules (YAML, environment variables, no profiles, `.env`) are in
[Engineering standards → Docker and configuration](engineering-standards.md#4-docker-and-configuration).

## 9. Validation code

| Rule | Status |
|---|---|
| Validate request DTOs with Jakarta Bean Validation annotations and `@Valid` in the controller. | **Standard** (*Phase 1 brief*) |
| Normalize input (trim, lower-case identifiers, blank → `null` for optional fields) in the record's compact constructor, before validation. | **Proposed** (ADR-015) |
| Give `@Pattern` a readable `message` (the default prints the regular expression). | **Proposed** |
| Give `@Size(min = …)` without `max` a custom message (the default prints `2147483647`). | **Proposed** |
| Custom constraints go to `common.validation` and return `true` for `null`. | **Proposed** |
