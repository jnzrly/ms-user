# Testing Standards

How CommerceX services are tested. Status labels are explained in
[Engineering standards](engineering-standards.md#status-labels). Reference:
[`ms-user` testing](../services/ms-user/technical/testing.md).

## 1. Test levels

| Level | Purpose | Tooling | Spring context | Database | Status |
|---|---|---|---|---|---|
| Unit | Business rules in the service implementation | JUnit, Mockito, AssertJ | none | none (repository mocked) | **Proposed** (as in `ms-user`) |
| Web layer | HTTP contract: status codes, JSON, validation, error format | `@WebMvcTest`, MockMvc, `@MockitoBean` for the service | web slice | none | **Proposed** |
| Integration | All layers together, real migrations and constraints | `@SpringBootTest`, `@AutoConfigureMockMvc`, Testcontainers | full | real PostgreSQL in Docker | **Proposed** (ADR-016) |
| Repository slice | Custom queries (`@Query`, complex derived queries) | `@DataJpaTest` + Testcontainers | JPA slice | real PostgreSQL | **Proposed** for custom queries; `ms-user` has only simple derived queries and no repository tests |

Every service has at least unit, web-layer and integration tests (**Standard** —
*Phase 1 brief*: basic unit and integration tests).

## 2. Unit tests

| Rule | Status |
|---|---|
| Create the class under test with `new`, passing mocks (possible because of constructor injection). No Spring context. | **Proposed** |
| Mock external collaborators (repository, `PasswordEncoder`); use real instances of simple, dependency-free classes (e.g. the mapper). | **Proposed** |
| Assert both the result and important side effects (`verify(repository, never()).save(any())` after a rejected request). | **Proposed** |
| Use `@ExtendWith(MockitoExtension.class)`. | **Proposed** |

### Component tests

Small classes with their own logic — mappers, DTO normalization, validation constraints,
entity lifecycle callbacks, the exception handler, configuration beans — get their own unit
tests in the same package, instead of being covered only indirectly through the service or
HTTP tests. **Proposed** (as in `ms-user`).

### Mutation-sensitive assertions

A test must fail when the code it covers is changed in a small but wrong way (a boundary
`<=` → `<`, a removed call, a condition forced to `true`). Rules, all **Proposed** (as in
`ms-user`, measured with PIT: every non-equivalent mutant is killed):

| Rule | Example |
|---|---|
| Test both sides of every limit: the last valid and the first invalid value. | username 50 ✔ / 51 ✘ |
| Where a limit is in bytes, also test multi-byte characters. | 36 × `ü` ✔ / 37 × `ü` ✘ |
| Give every field a distinct value in mapping tests; compare whole objects where possible. | `assertThat(response).isEqualTo(new UserResponse(...))` |
| Test `null` and blank input explicitly. | `new CreateUserRequest(null, null, …)` |
| Assert exact messages for validation and error responses. | `"must be at most 72 bytes long (UTF-8)"` |
| Assert side effects **and their absence**. | `verifyNoInteractions(passwordEncoder)` after a rejected request |
| Where logging is a requirement (diagnostics, no personal data), assert the log with `OutputCaptureExtension`. | constraint name logged, email not |
| Cover the `else` branch of defensive conditions. | non-enum parse error → generic message |
| Pin environment-dependent behaviour. | lower-casing under a Turkish default locale |

## 3. Web-layer (controller) tests

| Rule | Status |
|---|---|
| `@WebMvcTest(<Controller>.class)` with the service as `@MockitoBean`. | **Proposed** |
| Test status codes, `Location` header, JSON shape (JSONPath), that no password field is returned, validation errors per field, and each exception → status mapping. | **Proposed** |
| Assert exact `detail` / field messages for important cases, so wording changes are deliberate. | **Proposed** |
| Verify the service is **not** called when validation fails (`verifyNoInteractions`). | **Proposed** |
| Request bodies as JSON text blocks (`"""…"""`), not serialized objects — the test then checks the real JSON contract. | **Proposed** |

## 4. Integration tests

| Rule | Status |
|---|---|
| `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Import(TestcontainersConfiguration.class)`. | **Proposed** |
| The database is a Testcontainers PostgreSQL with the **same image** as `compose.yaml` (`postgres:19-alpine`), connected via `@ServiceConnection`. | **Proposed** (ADR-016) |
| No in-memory database (H2) and no `ddl-auto: create-drop` in tests: Liquibase runs the real changelogs. | **Proposed** (ADR-016) |
| Tests never use the developer's local database or `.env` credentials. | **Standard** (secrets rule) |
| Cover at least: the full CRUD lifecycle, uniqueness rules, database constraints, password hashing (where relevant), and timestamp behaviour. | **Proposed** |
| Keep the number of distinct Spring test configurations small, so contexts (and containers) are reused across test classes. | **Proposed** |

## 5. Testcontainers usage policy

**Proposed** (ADR-016):

- Testcontainers is used for anything that needs a real PostgreSQL.
- One `TestcontainersConfiguration` class per service, in the root test package, defines the
  container bean with `@ServiceConnection`.
- Docker must be running for the full test suite; integration tests **fail** (not skip)
  without it, so a "green" build always includes them.
- The `testcontainers-junit-jupiter` module (`@Testcontainers`, `@Container`) is not needed
  with this approach. **ms-user deviation:** it is declared in `build.gradle` but unused.

## 6. Test naming

**Not yet standardized** — `ms-user` uses two styles:

| Style | Used in | Example |
|---|---|---|
| `method_expectedBehaviourCondition` | unit and web-layer tests | `create_rejectsDuplicateUsername`, `getById_returns404WhenMissing` |
| Sentence-like scenario names | integration tests | `fullCrudLifecycle`, `updatingUnknownUserReturns404` |

**Proposed** standard: `method_expectedBehaviour[When/For condition]` for unit and web-layer
tests (what is tested is a method), descriptive scenario names for integration tests (what
is tested is a use case). Test classes are named `<ClassUnderTest>Test`; integration test
classes `<Domain>ApiIntegrationTest`. Test packages mirror the production packages
(integration tests in `<domain>.integration`).

## 7. Test data management

| Rule | Status |
|---|---|
| Each test creates the data it needs; tests do not depend on each other or on execution order. | **Proposed** |
| Integration tests clean the tables they use before each test (`@BeforeEach repository.deleteAll()`). | **Proposed** (as in `ms-user`) |
| Small factory methods in the test class (`createRequest()`, `createUser(...)`) instead of shared fixture files. | **Proposed** |
| No real personal data; use obviously fake values (`example.com` emails). | **Standard** |
| No seed data or SQL fixture files | **Proposed** |
| Shared test-data builders across test classes | **Not yet standardized** |

## 8. Running tests

```bash
./gradlew test                              # all tests; Docker required
./gradlew test --tests '*UserServiceImplTest'   # one class
./gradlew build                             # compile + tests + coverage + quality checks + jar
./gradlew test jacocoTestReport             # coverage report: build/reports/jacoco/test/html/index.html
```

| Rule | Status |
|---|---|
| `./gradlew build` must pass before a change is considered done. | **Standard** |
| Every pull request runs `./gradlew clean build` in CI (all tests, including integration tests with Testcontainers). | **Standard** (ADR-021) |
| Line coverage of a service is at least **80 %** (JaCoCo, `jacocoTestCoverageVerification`, part of `build`). The threshold is the `coverageMinimum` property in `build.gradle`. Raise coverage with tests; do not lower the threshold or exclude code to pass. | **Standard** (ADR-021) |
| Tests are written or updated in the same change as the code. | **Standard** (*Standards brief*: keep docs and implementation in sync; same principle for tests) |

## 9. Not yet standardized

| Topic | Current state |
|---|---|
| Mutation testing in the build (PIT plugin, minimum score) | Not configured; `ms-user` was measured manually with a Gradle init script (119/122 mutants killed, 3 equivalent), see [ms-user testing](../services/ms-user/technical/testing.md#running-pit-yourself) |
| Architecture tests (ArchUnit) enforcing layering and module rules | Not used |
| Contract tests between services | No inter-service communication yet |
| Performance / load tests | None |
| Automated test of Liquibase rollbacks | Verified manually once for `ms-user` |
| Per-class or per-package coverage thresholds | Only the service-wide line threshold (80 %) is enforced |
