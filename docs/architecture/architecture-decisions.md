# Architecture Decision Records (ADR)

This file records the architectural decisions of CommerceX: what was decided, why, and
what follows from it.

## How to read this file

| Status | Meaning |
|---|---|
| **Accepted** | Decided. The project owner required it or explicitly approved it. All services follow it. |
| **Proposed** | Implemented in `ms-user` or recommended, but **not yet explicitly approved** as a project-wide rule. New services follow it by default; the owner can accept, change or reject it. |
| **Deprecated** | No longer valid; kept for history. (None yet.) |

**Evidence.** Each decision names its source, so it can be checked:

| Source | What it is |
|---|---|
| *Phase 1 brief* | The owner's original specification for project initialization and the user module |
| *Rename request* | The owner's request to name the service `ms-user` and rename the database accordingly |
| *ms-user review* | The code review whose recommendations the owner approved in full |
| *Version upgrade* | The owner's request to move to Java 25 and PostgreSQL 19 |
| *Standards brief* | The owner's brief that requested these architecture standards |
| *ms-user implementation* | Code that exists, but whose design was chosen during implementation without separate approval |
| *ELK request* | The owner's request to connect `ms-user` to Elasticsearch, Logstash and Kibana, the owner's choices on log transport, log format and where the stack lives, and the owner's approval of the result |
| *Engineering standards brief* | The owner's brief that requested the Git conventions, CI checks, quality gates and security scans of ADR-021 |
| *Pagination request* | The owner's request (2026-12-08) to page `GET /api/v1/users` using the convention proposed in the API standards |

**Changing a decision.** Add a new ADR (or change the status of an existing one to
*Deprecated* with a reference to its replacement). Do not silently edit the decision text of
an accepted ADR.

## Index

| ADR | Title | Status |
|---|---|---|
| [001](#adr-001-independent-services-each-owning-its-database) | Independent services, each owning its database | Accepted |
| [002](#adr-002-baseline-technology-stack) | Baseline technology stack | Accepted |
| [003](#adr-003-layered-package-structure-inside-each-service) | Layered package structure inside each service | Accepted |
| [004](#adr-004-liquibase-owns-the-schema-hibernate-only-validates) | Liquibase owns the schema; Hibernate only validates | Accepted |
| [005](#adr-005-uuid-primary-keys) | UUID primary keys | Accepted |
| [006](#adr-006-timestamps-are-utc-localdatetime) | Timestamps are UTC `LocalDateTime` | Accepted |
| [007](#adr-007-case-insensitive-user-identifiers) | Case-insensitive user identifiers | Accepted |
| [008](#adr-008-bcrypt-password-hashing-without-spring-security-for-now) | BCrypt password hashing, without Spring Security for now | Accepted |
| [009](#adr-009-configuration-and-secrets-through-environment-variables) | Configuration and secrets through environment variables | Accepted |
| [010](#adr-010-no-shared-libraries-between-services-for-now) | No shared libraries between services (for now) | Accepted |
| [011](#adr-011-introduce-technologies-only-when-a-requirement-needs-them) | Introduce technologies only when a requirement needs them | Accepted |
| [012](#adr-012-path-based-api-versioning) | Path-based API versioning | Accepted |
| [013](#adr-013-rfc-9457-problem-details-as-the-error-format) | RFC 9457 Problem Details as the error format | Proposed |
| [014](#adr-014-hand-written-mappers) | Hand-written mappers | Proposed |
| [015](#adr-015-java-records-for-dtos) | Java records for DTOs | Proposed |
| [016](#adr-016-integration-tests-against-real-postgresql-with-testcontainers) | Integration tests against real PostgreSQL with Testcontainers | Proposed |
| [017](#adr-017-one-env-file-shared-by-docker-compose-and-the-application) | One `.env` file shared by Docker Compose and the application | Proposed |
| [018](#adr-018-java-package-root-for-services) | Java package root for services | Proposed |
| [019](#adr-019-local-log-stack-elk-with-ecs-json-log-files) | Local log stack (ELK) with ECS JSON log files | Accepted |
| [020](#adr-020-request-ids-and-request-logging) | Request ids and request logging | Accepted |
| [021](#adr-021-engineering-standards-enforced-in-ci) | Engineering standards enforced in CI | Accepted (tool choices Proposed) |
| [022](#adr-022-paged-collection-endpoints) | Paged collection endpoints | Accepted (implementation details Proposed) |

Topics that have **no decision yet** are listed under [Open questions](#open-questions).

---

## ADR-001: Independent services, each owning its database

**Status:** Accepted — *Standards brief*, *Rename request*

**Context.** The Phase 1 brief started CommerceX as a modular monolith with the goal of
evolving into microservices, and asked for module boundaries that allow later extraction.
The first module was then named and built as a service (`ms-user`), and the standards brief
lists further services (`ms-auth`, `ms-product`, `ms-inventory`, `ms-cart`, `ms-order`,
`ms-payment`, `ms-notification`) and requires independent database ownership.

**Decision.**

- Each CommerceX service is a separate Spring Boot application named `ms-<domain>`.
- Each service owns exactly one database. **No other service reads or writes it.**
- There is **no shared database** between services.
- A service's data is only available to others through that service's API.

**Consequences.**

- Services can be changed, deployed and scaled independently.
- Data that spans services cannot be joined in SQL; it must be fetched through APIs (or,
  later, events). How services communicate is **not decided yet** (see
  [Open questions](#open-questions)).
- `ms-user` still has the internal package layout of the original modular-monolith plan
  (`common` + `user` module). That layout is compatible with this decision; see ADR-003
  and ADR-018.

## ADR-002: Baseline technology stack

**Status:** Accepted — *Phase 1 brief*, *Version upgrade*

**Context.** All services should be built with the same tools so that developers can move
between them and knowledge is reused.

**Decision.**

| Concern | Choice |
|---|---|
| Language | Java **25** |
| Framework | Spring Boot (currently 4.2.0): Spring Web MVC, Spring Data JPA |
| Database | PostgreSQL **19** |
| Schema migrations | Liquibase |
| Build | Gradle with Groovy DSL, via the Gradle wrapper |
| Boilerplate | Lombok |
| Validation | Jakarta Bean Validation |
| Local infrastructure | Docker / Docker Compose |

**Consequences.**

- A service that needs something different (e.g. another database type) requires its own
  ADR.
- Upgrades (Java, Spring Boot, PostgreSQL) should be done for all services together, so the
  stack stays uniform.
- A PostgreSQL major-version upgrade needs a data migration (dump/restore); data volumes
  of different major versions are incompatible.

## ADR-003: Layered package structure inside each service

**Status:** Accepted — *Phase 1 brief*

**Context.** Business logic must stay separate from HTTP and persistence code, so that it
is testable and changes in one layer do not ripple through the others.

**Decision.** Each service uses the layers controller → service → repository, with DTOs at
the API boundary and a dedicated mapper:

```text
<root package>
├── common
│   ├── config
│   ├── exception
│   └── (validation, web, response — only when needed)
└── <domain>
    ├── controller
    ├── service
    │   └── impl
    ├── repository
    ├── entity
    ├── dto
    │   ├── request
    │   └── response
    ├── mapper
    └── exception
```

- Controllers contain no business logic and never touch repositories or entities.
- Business rules and transactions live in the service implementation.
- Services expose an interface (`<Domain>Service`) with an implementation in
  `service.impl` (`<Domain>ServiceImpl`).
- Entities never appear in API requests or responses.
- Dependencies are injected through constructors only.

**Consequences.** More files than a "controller talks to repository" approach, but each
class has one job and can be tested alone. The root package name is decided in ADR-018.

## ADR-004: Liquibase owns the schema; Hibernate only validates

**Status:** Accepted — *Phase 1 brief* (Liquibase, no `ddl-auto=update`), *ms-user review*
(explicit rollback blocks)

**Context.** Hibernate's `ddl-auto=update` cannot rename or drop columns or migrate data,
leaves no history, and can produce different schemas in different environments.

**Decision.**

- Every schema change is a Liquibase changeset in version control.
- `spring.jpa.hibernate.ddl-auto` is `validate`: Hibernate checks the entities against the
  schema at startup and never changes it.
- Applied changesets are never edited; corrections are new changesets.
- Changesets that Liquibase cannot undo automatically (e.g. raw `sql`) get an explicit
  `rollback` block.

**Consequences.** Schema changes take a little more effort (changelog + entity), but they
are reviewable, repeatable and fail fast: a mismatch between entity and schema stops the
application at startup.

## ADR-005: UUID primary keys

**Status:** Accepted — *Phase 1 brief* (UUID primary key for users)

**Context.** Ids are exposed in URLs and will be referenced across services.

**Decision.** Entities use `UUID` primary keys (PostgreSQL type `UUID`). In `ms-user` the
value is generated by Hibernate on first save (`@GeneratedValue(strategy =
GenerationType.UUID)`, random UUIDs).

**Consequences.**

- Ids are not guessable or countable (unlike `1, 2, 3, ...`) and can be created without
  asking the database, which simplifies future cross-service references.
- UUIDs are larger than numeric ids and random UUIDs give less index locality. This is not
  a concern at the current scale. Whether to use time-ordered UUIDs (UUIDv7) in future
  services is **not yet standardized**.

## ADR-006: Timestamps are UTC `LocalDateTime`

**Status:** Accepted — *Phase 1 brief* (`createdAt`/`updatedAt` as `LocalDateTime`),
*ms-user review* (always UTC)

**Context.** `LocalDateTime` and PostgreSQL `TIMESTAMP` carry no time zone. When servers
in different time zones write the current local time, stored values become ambiguous.

**Decision.**

- Audit timestamps are `LocalDateTime` fields stored in `TIMESTAMP` (without time zone)
  columns and **always contain UTC** (`LocalDateTime.now(ZoneOffset.UTC)`).
- They are truncated to microseconds, PostgreSQL's precision.

**Consequences.**

- Values are unambiguous as long as every writer follows the rule.
- The API returns them without an offset (e.g. `2026-12-05T16:01:40.488404`); clients must
  know they are UTC. `Instant` with `TIMESTAMPTZ` would make this explicit; switching would
  need a new ADR and a migration.

## ADR-007: Case-insensitive user identifiers

**Status:** Accepted — *ms-user review*

**Context.** With case-sensitive comparison, `JohnDoe` and `johndoe` could be two different
users, which allows impersonation. The same is true for email addresses.

**Decision.** `ms-user` lower-cases (with `Locale.ROOT`) and trims usernames and emails
before validation, uniqueness checks and storage.

**Consequences.** Users cannot choose the capitalization of their username. The database
unique constraints stay simple (on the lower-cased value). This decision covers `ms-user`'s
identifiers; whether other services apply the same rule to their own identifiers (e.g.
product SKUs) is decided per case.

## ADR-008: BCrypt password hashing, without Spring Security for now

**Status:** Accepted — *Phase 1 brief* (BCrypt; no Spring Security/JWT in Phase 1),
*ms-user review* (72-byte limit)

**Context.** Passwords must never be stored in plain text. Authentication and authorization
were explicitly postponed to a later phase.

**Decision.**

- Passwords are hashed with BCrypt (`BCryptPasswordEncoder`, default strength 10) before
  they are stored.
- Only the `spring-security-crypto` library is used — not Spring Security's filter chain.
- Password input is limited to 72 **bytes** (BCrypt's maximum), validated before hashing.
- Password hashes are never returned by any API and never logged.

**Consequences.** All endpoints are currently unauthenticated. Introducing Spring Security
and JWT is a future decision (see [Open questions](#open-questions)); it will need its own
ADR.

## ADR-009: Configuration and secrets through environment variables

**Status:** Accepted — *Phase 1 brief* (credentials via environment variables, no hardcoded
passwords, `.env.example`), *ms-user review* (one set of `DB_*` variables)

**Context.** Configuration that differs between environments (hosts, ports, credentials)
must not be compiled into the application, and secrets must not be committed.

**Decision.**

- Environment-specific values come from environment variables, referenced in
  `application.yml` as `${NAME}` or `${NAME:default}`.
- Secrets (passwords) have **no default** in `application.yml`.
- Each service has a committed `.env.example` with placeholder values; the real `.env` is
  git-ignored.
- Docker Compose and the application use the **same** `DB_*` variable names
  (`DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`).

**Consequences.** One source of truth per environment. Production deployments must provide
the variables (how — secret manager, orchestrator — is not decided yet).

## ADR-010: No shared libraries between services (for now)

**Status:** Accepted — *Standards brief* ("do not create unnecessary shared libraries")

**Context.** Shared libraries couple services: a change forces coordinated releases, and
the library tends to collect business logic.

**Decision.**

- Each service keeps its own `common` package (exception base classes, global exception
  handler, configuration).
- Similar code in several services is **copied**, not extracted, until there is a concrete
  need that justifies a shared library — and then only through a new ADR.
- Business logic and entities are never shared.

**Consequences.** Some infrastructure code (e.g. the global exception handler) will exist
in several services and can drift apart. The [standards](../standards/engineering-standards.md)
describe how it should look so the copies stay consistent.

## ADR-011: Introduce technologies only when a requirement needs them

**Status:** Accepted — *Phase 1 brief*, *Standards brief*

**Context.** The roadmap mentions Spring AI, Spring Cloud, MongoDB, Apache Cassandra,
Apache Kafka and RabbitMQ.

**Decision.** None of these is used yet. A technology is introduced only when a concrete
requirement needs it, with an ADR that explains the requirement, alternatives and
consequences. Being on the roadmap is not a reason.

**Consequences.** The system stays simple until complexity is justified. The roadmap is a
list of candidates, not a commitment.

## ADR-012: Path-based API versioning

**Status:** Accepted — *Phase 1 brief* (base endpoint `/api/v1/users`)

**Decision.** REST endpoints are served under `/api/v<major>/...`, starting with `v1`.
A breaking change gets a new major version; non-breaking additions stay in the current
version.

**Consequences.** Versions are visible and easy to route. How long an old version is kept
after a new one is released is **not yet standardized**.

## ADR-013: RFC 9457 Problem Details as the error format

**Status:** Proposed — *ms-user implementation*

**Context.** The Phase 1 brief asked for "consistent and meaningful API error responses"
without prescribing a format, and listed a `common.response` package. `ms-user` uses
Spring's built-in `ProblemDetail` (RFC 9457) instead of a custom error class, and the
`common.response` package was not created.

**Decision (proposed).** All services return errors as RFC 9457 Problem Details
(`application/problem+json`) with `status`, `title`, `detail`, `instance`, and an `errors`
object for field validation errors. Details:
[Error handling standards](../standards/error-handling-standards.md).

**Consequences.** A standard format that Spring supports natively, so Spring's own errors
(wrong method, wrong content type) have the same shape. Not chosen yet: machine-readable
error codes.

## ADR-014: Hand-written mappers

**Status:** Proposed — *ms-user implementation*

**Context.** The Phase 1 brief required a dedicated mapper class but no tool. The pre-Phase-1
code used MapStruct; `ms-user` replaced it with a hand-written `@Component`.

**Decision (proposed).** Mappers are plain Java classes. MapStruct (or another generator) is
only introduced if mapping code becomes large and repetitive, with an ADR.

**Consequences.** No annotation processor and every mapping is visible; more code to write
for large DTOs.

## ADR-015: Java records for DTOs

**Status:** Proposed — *ms-user implementation*

**Decision (proposed).** Request and response DTOs are Java `record`s. Input normalization
(trimming, lower-casing) happens in the record's compact constructor, so validation sees the
normalized value.

**Consequences.** DTOs are immutable and need no Lombok. Records cannot be partially
constructed, which fits `PUT` (full replacement) but would need a different approach for a
future `PATCH`.

## ADR-016: Integration tests against real PostgreSQL with Testcontainers

**Status:** Proposed — *ms-user implementation*

**Context.** The pre-Phase-1 code tested against H2 with `ddl-auto=create-drop`, which
neither runs the Liquibase changelogs nor behaves exactly like PostgreSQL.

**Decision (proposed).** Integration tests start a throwaway PostgreSQL container of the
same image as Docker Compose via Testcontainers and `@ServiceConnection`. In-memory
databases (H2) are not used.

**Consequences.** Tests exercise the real migrations, constraints and SQL dialect. Docker
must be running for the full test suite.

## ADR-017: One `.env` file shared by Docker Compose and the application

**Status:** Proposed — *ms-user implementation*

**Decision (proposed).** `application.yml` imports `.env` with
`spring.config.import: optional:file:.env[.properties]`, so the same file configures Docker
Compose and the application during local development. Real environment variables take
precedence.

**Consequences.** Simple local setup. The file is resolved relative to the **working
directory**; starting the application from another directory fails with an unclear
authentication error.

## ADR-018: Java package root for services

**Status:** Proposed — *ms-user implementation*

**Context.** `ms-user` uses the root package `com.commercex` with sub-packages `common`
and `user` and the main class `com.commercex.MsUserApplication` — the layout of the original
modular-monolith plan. In separate services, every service would then have its own
`com.commercex.common` package.

**Decision (proposed).** Keep this layout for all services: root package `com.commercex`,
main class `com.commercex.Ms<Domain>Application`, shared infrastructure in
`com.commercex.common`, domain code in `com.commercex.<domain>`.

**Alternative.** A service-specific root (`com.commercex.user`, `com.commercex.product`)
would make class names unique across services (useful if code is ever shared or services are
merged) but would require moving all `ms-user` packages.

**Consequences.** Needs an explicit choice before `ms-auth` is created, because changing
it later means moving packages in every service.

## ADR-019: Local log stack (ELK) with ECS JSON log files

**Status:** Accepted — *ELK request* (the owner chose ELK and the options below and
approved the result)

**Context.** Logs were only plain console text: not searchable, and gone once the terminal
is closed. The owner asked to connect `ms-user` to the ELK stack (Elasticsearch, Logstash,
Kibana). The log format was an open question.

**Decision.**

- **Format:** the application logs plain text to the console and, when `LOG_FILE` is set,
  also writes a file in **Elastic Common Schema (ECS) JSON**, using Spring Boot's built-in
  structured logging (`logging.structured.format.file: ecs`). No extra logging library.
- **Transport:** file-based. Logstash reads the log folder (read-only mount) with the
  `file` input and `json` codec and writes to the Elasticsearch data stream
  `logs-<service>-default` (for `ms-user`: `logs-ms_user-default`; a data stream dataset
  name may not contain `-`).
- **Infrastructure:** Elasticsearch, Logstash and Kibana run locally from a separate Compose
  file, `compose.elk.yaml` (project `ms-user-elk`), so `docker compose up` still starts only
  PostgreSQL. Ports on `127.0.0.1` only, security on (login `elastic`), TLS off.
- **Tests** never write the log file (`build.gradle` sets `LOG_FILE` empty for `test`).

**Alternatives considered.**

| Alternative | Why not (for now) |
|---|---|
| The application sends logs to Logstash over TCP (`logstash-logback-encoder`) | New library and a `logback-spring.xml`; log lines are lost while Logstash is down. |
| Filebeat instead of Logstash | Lighter, but the owner chose Logstash. Filebeat can be added in front of Logstash later. |
| JSON on the console as well | Hard to read in the terminal; the file is enough for ELK. |
| ELK in `compose.yaml` | Every `docker compose up` would start 2–3 GB of extra containers. |

**Consequences.** Logs are searchable in Kibana without code changes. The existing logging
rules (no personal data, constraint names only) matter more, because everything in the log
becomes searchable. The stack lives in the `ms-user` repository although it will serve all
services; where shared infrastructure lives is decided together with the repository layout
for multiple services (open question). Request ids were decided separately in
[ADR-020](#adr-020-request-ids-and-request-logging).

---

## ADR-020: Request ids and request logging

**Status:** Accepted — *logging request* (the owner asked for request logs and business
event logs and chose the options below)

**Context.** With the ELK stack (ADR-019) the logs became searchable, but almost nothing was
logged: only unexpected errors and constraint violations. Successful requests and changes
were invisible, and the lines of one request could not be grouped. Correlation ids and the
request id header were open questions.

**Decision.**

- **Request id:** every request gets an id. A valid `X-Request-Id` request header (1–64
  letters, digits, `-` or `_`) is used as it is, so a caller (later a gateway or another
  service) can follow one request; anything else is replaced by a new UUID, because the
  value is written into logs and headers. The id is returned in the `X-Request-Id` response
  header on every response, including errors. It is **not** added to the JSON body; the
  error format (ADR-013) is unchanged.
- **MDC:** the id is in the MDC as `http.request.id` (ECS field name) while the request is
  handled, so every log line of the request carries it: as a field in the ECS log file, and
  in square brackets on the console (`logging.pattern.correlation`).
- **Request log:** one `INFO` line per request after the response:
  `POST /api/v1/users -> 201 (35 ms)`, with the ECS fields `http.request.method`,
  `url.path`, `http.response.status_code` and `event.duration` (nanoseconds). Only method,
  path, status and duration: no query string, headers, body or client IP, because they can
  contain personal data.
- **Business events:** the service logs creating, updating and deleting a user at `INFO`
  with the user id only (`user.id`), plus the new status on update; never names, email or
  phone. The line is written **after the transaction committed**, so a rolled-back change is
  never logged.
- **Where:** one servlet filter, `common.web.RequestLoggingFilter` (runs first), and the
  log calls in the service. Controllers do not log.

**Alternatives considered.**

| Alternative | Why not |
|---|---|
| Always generate the id, ignore the header | Simpler, but one request could not be followed across services later. |
| Also return the id in the Problem Details body | Changes the error format and every documented error example. The header is enough for a client to report it. |
| Log query string and client IP | They can contain personal data (e.g. an email in a query parameter); IP addresses count as personal data. |
| Tomcat access log | Separate file and format, no request id from the MDC, not ECS. |
| Micrometer Tracing (trace and span ids) | Meant for distributed tracing across services, which does not exist yet; adds dependencies. Can replace the custom id when services talk to each other. |

**Consequences.** Every request now writes one log line, so the log grows with traffic.
The `X-Request-Id` header is part of the API (documented in the API standards). The logging
rules for expected client errors stay: no exception log, only the request line with the
status. Log levels per environment remain open.

---

## ADR-021: Engineering standards enforced in CI

**Status:** Accepted — *Engineering standards brief* (the owner specified the rules, the
tools to use where named, the 80 % coverage threshold and Java 25). The concrete choices
made during implementation are **Proposed**: the Palantir formatter, the Checkstyle rule
set, the license allowlist and the Dependabot grouping.

**Context.** Conventions were documented but checked only by hand, and there was no CI
apart from a branch name and commit message check. The owner asked for Git, pull request,
build, quality and security rules that every pull request must pass.

**Decision.**

- **Git conventions** checked on every pull request by `.github/workflows/standards.yml`:
  branch `<type>/<description>` (≤ 64 characters); Conventional Commits with a mandatory
  scope and an uppercase description (≤ 256 characters) for commit subjects and pull
  request titles; non-empty pull request description with a template.
- **Build**: `./gradlew clean build` on Temurin JDK 25. Quality gates are attached to
  Gradle's `check`, so the same command enforces them locally and in CI: JaCoCo line
  coverage ≥ 80 % (configurable), Checkstyle, Spotless (`spotlessCheck` only in CI) and a
  dependency license allowlist.
- **Security**: GitHub Dependency review (fails on HIGH/CRITICAL), Gradle dependency graph
  submission, Dependabot (Gradle and GitHub Actions, never auto-merged), Gitleaks
  (redacted), CodeQL (`security-extended`).
- **Branch protection** is a GitHub ruleset (`.github/rulesets/`), configured by the owner.

Details: [Git, CI/CD and quality standards](../standards/git-and-ci-standards.md).

**Alternatives considered.**

| Alternative | Why not |
|---|---|
| google-java-format | 2-space indentation would rewrite every line of `ms-user`; Palantir keeps the existing 4-space style and changed only line wrapping in 18 files. |
| One CI job for build, tests and all quality gates | Simpler and runs the tests once, but a single check cannot make each gate a separate required check, which the owner asked for (2026-12-07). Tests now run in three parallel jobs. |
| `gitleaks/gitleaks-action` | Needs a license key for organization accounts; the pinned CLI with checksum verification does the same without a key. |
| CodeQL `build-mode: none` | Does not see exactly what Gradle compiles; a manual Gradle build is more accurate. |
| Dependency review license check | Only covers changed dependencies that GitHub can identify; the Gradle license report covers the whole runtime classpath and produces a report. |

**Consequences.** Pull requests that break a rule cannot be merged once the ruleset is
active. `ms-user` was reformatted once (whitespace only) to satisfy Spotless. New services
copy the Gradle configuration and the `config/` folder. Liquibase's license (FSL-1.1) is
currently allowed for that module only, pending the open question below.

---

## ADR-022: Paged collection endpoints

**Status:** Accepted — *Pagination request* (the owner approved the convention proposed in
the API standards). The implementation details listed as *Proposed* below were chosen during
implementation and are **Proposed**.

**Context.** `GET /api/v1/users` loaded and returned every user in one response, in no
defined order. With a growing table this makes response time and memory grow with the
number of users, and clients could not rely on the order. Pagination was an open question
with a proposed convention in the API standards.

**Decision.**

- Collection endpoints take Spring Data's `page` (0-based), `size` and `sort`
  (`<field>,<asc|desc>`, repeatable) query parameters through a `Pageable` controller
  parameter. Defaults: `page=0`, `size=20`, `sort=createdAt,desc`. Maximum `size`: `100`.
- The response is Spring Data's stable page format (`PagedModel`):
  `{"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}`.
- Only fields explicitly allowed per endpoint can be sorted by; anything else → `400`.
  `ms-user` allows `createdAt`, `updatedAt`, `username` and `email`.
- *Proposed:* the maximum is enforced with `spring.data.web.pageable.max-page-size`, which
  **reduces** a larger `size` to 100 instead of rejecting it; invalid `page`/`size` values
  fall back to the defaults (Spring Data's behaviour).
- *Proposed:* the allowed sort fields are checked in the service implementation; a
  violation throws `UnsupportedSortException`, a subclass of the new base class
  `common.exception.BadRequestException` (→ `400`), following the error-handling rule that
  a new category gets a base class and one handler method.
- *Proposed:* the service appends `id` as the last sort key, so users with equal sort
  values (e.g. the same `createdAt`) have a fixed order and never skip or repeat between
  pages.

**Alternatives considered.**

| Alternative | Why not |
|---|---|
| Keep returning a plain array, paged by query parameters only | Clients could not see the total or the number of pages. |
| Serialize `Page<T>` directly | Spring Data warns that `PageImpl`'s JSON is not stable across versions; `PagedModel` is the supported format. |
| Reject `size > 100` with `400` | Stricter, but needs custom code; Spring's built-in limit reduces the value. Can be changed if the owner prefers rejection. |
| Let Spring Data reject unknown sort fields itself | It only rejects fields that do not exist (and with `500`, as `PropertyReferenceException`); existing but sensitive fields such as `password` would be sortable. |
| Keyset (cursor) pagination | Faster on very large tables, but not what the convention proposes and not supported by `Pageable`. |

**Consequences.**

- **Breaking change inside `v1`.** The list response changed from a JSON array to a page
  object. The API standards treat changing a response type as breaking (new version). It was
  changed in place because no client uses the API yet (no other service exists, Phase 1);
  later breaking changes need a new version.
- Each list request runs two queries: the page (`LIMIT`/`OFFSET`) and a `count(*)` for the
  totals. Very deep pages (`OFFSET` in the millions) get slower.
- `created_at`, the default sort column, has **no index** yet, so PostgreSQL sorts the whole
  table on every list request. `username` and `email` are indexed through their unique
  constraints. Adding an index is a new Liquibase changeset; the index naming convention is
  not yet standardized (see open questions).
- A new collection endpoint (in any service) follows this ADR; the details are in the
  [API standards](../standards/api-standards.md#6-pagination-and-sorting).

---

## Open questions

Topics with **no decision**. Do not settle them implicitly in code; raise them with the
project owner and record the outcome as an ADR.

| Topic | Why it matters / current state |
|---|---|
| Repository layout for multiple services | The repository root currently **is** `ms-user`. Adding `ms-auth` needs a decision: one repository with a folder per service (and how the Gradle build is organized), or one repository per service. |
| Communication between services | Synchronous REST, asynchronous messaging (Kafka/RabbitMQ are on the roadmap), or both — and for which interactions. Nothing exists yet. |
| Authentication and authorization design | Role of `ms-auth`, token format (JWT is mentioned in the roadmap), how other services validate requests, where user credentials live (currently in `ms-user`). |
| Local port allocation | Which HTTP and database ports each service uses locally so several can run at once. |
| Index on the default sort column | `GET /api/v1/users` sorts by `created_at`, which has no index ([ADR-022](#adr-022-paged-collection-endpoints)). Needs a decision on the index naming convention (`ix_<table>_<column>` is proposed in the database standards) before a changeset adds it. |
| Filtering of collection endpoints | Paging and sorting exist (ADR-022); filter parameters (e.g. by status) are not designed. |
| Response envelope | The Phase 1 brief listed a `common.response` package; `ms-user` returns resources directly without a wrapper. |
| Machine-readable error codes | Clients currently distinguish errors by `detail` text. |
| Optimistic locking (`@Version`) | Not used; concurrent updates overwrite each other. |
| Soft delete vs hard delete | `ms-user` deletes rows permanently. |
| Health checks and metrics (Actuator) | Not used. |
| Containerizing the services (Dockerfile) and deployment | Only PostgreSQL runs in Docker today. |
| API description (OpenAPI) | Not generated. |
| Strictness of JSON input | Unknown fields are ignored and some type coercions are accepted (see [API standards](../standards/api-standards.md#3-request-dtos)). |
| Liquibase license | Liquibase 5 (`liquibase-core`) is under the Functional Source License 1.1, not an OSI open-source license. It is allowed for that module in the license check (ADR-021) until the owner confirms it is acceptable, or decides to pin Liquibase 4.x (Apache-2.0) or use another tool. |
| License policy | The license allowlist was derived from the dependencies in use; it is not a legal policy. |
| Required pull request approvals | 0 while there is one maintainer; to be raised when a second reviewer joins. |
| `develop` branch | Workflows and the ruleset already cover `develop`, but no `develop` branch or branching model (Git Flow vs trunk-based) has been decided. |
