# Engineering Standards

The rules every CommerceX service follows. They are derived from the existing `ms-user`
implementation and the project owner's requirements, and are backed by the
[architecture decisions](../architecture/architecture-decisions.md).

A service may deviate from a rule **only** with a documented decision (an ADR or a
documented exception in the service's docs).

## Status labels

Every rule carries one of these labels:

| Label | Meaning | What to do |
|---|---|---|
| **Standard** | Required by the project owner or explicitly approved, and implemented. | Follow it. |
| **Proposed** | Implemented in `ms-user` or recommended, but not yet explicitly approved project-wide. | Follow it by default; mention it if you think it should change. |
| **Not yet standardized** | No decision exists. | Do not invent a convention silently. Raise the question with the project owner and record the answer. |
| **ms-user deviation** | `ms-user` does not (fully) meet the rule today. | Do not copy the deviation into new services. |

## Standards documents

| Document | Covers |
|---|---|
| This file | Service architecture, security, Docker and configuration, dependencies, new technologies, new-service checklist |
| [Coding conventions](coding-conventions.md) | Java, Spring Boot, packages, naming, Lombok, dependency injection |
| [API standards](api-standards.md) | URLs, HTTP methods, status codes, DTOs, validation, pagination, versioning |
| [Database standards](database-standards.md) | PostgreSQL, entities, ids, naming, Liquibase, constraints, transactions, timestamps, ownership |
| [Error handling standards](error-handling-standards.md) | Exceptions, global handler, error format, status mapping, logging, sensitive data |
| [Testing standards](testing-standards.md) | Unit, web-layer and integration tests, naming, test data, Testcontainers |
| [Git, CI/CD and quality standards](git-and-ci-standards.md) | Branch names, commit messages, pull requests, CI workflows, formatting, Checkstyle, coverage, security scans, licenses, branch protection |

---

## 1. Service architecture

### Responsibilities and boundaries

| Rule | Status |
|---|---|
| Each service is a separate Spring Boot application named `ms-<domain>` (lower-case, hyphen-separated, singular domain noun: `ms-user`, `ms-order`). | **Standard** (ADR-001, *Rename request*) |
| Each service owns one business capability and is the **only** writer and reader of that capability's data. | **Standard** (ADR-001) |
| A service's responsibility is written down in the [service catalog](../architecture/service-catalog.md) before implementation starts. | **Proposed** |
| A service does not contain business logic that belongs to another service's domain. | **Standard** (ADR-001) |

### Service independence

| Rule | Status |
|---|---|
| No shared database; no service connects to another service's database. | **Standard** (ADR-001) |
| No shared JPA entities or business classes between services. | **Standard** (ADR-010) |
| Each service can be built, tested and started on its own. | **Standard** |
| A service's tests do not require other services to be running. | **Proposed** |

### Communication between services

**Not yet standardized.** No service talks to another today. Before the first interaction is
implemented, the project owner decides (as an ADR): synchronous REST and/or asynchronous
messaging, how calls are authenticated, and how failures are handled. Until then:

- Do not add HTTP clients, message brokers or service discovery to a service.
- Do not reach into another service's database as a workaround.

### Shared code vs service-specific code

| Rule | Status |
|---|---|
| No shared libraries between services; infrastructure code (exception base classes, global exception handler, config) lives in each service's own `common` package. | **Standard** (ADR-010) |
| When copying infrastructure code from another service, keep it consistent with these standards rather than inventing a variant. | **Standard** |
| A shared library may only be introduced through an ADR, and never for business logic or entities. | **Standard** (ADR-010) |

### Introducing new technologies

| Rule | Status |
|---|---|
| A new framework, database, broker or major library is introduced only for a concrete requirement, through an ADR (requirement, alternatives, consequences). | **Standard** (ADR-011) |
| Being on the roadmap (Spring AI, Spring Cloud, MongoDB, Cassandra, Kafka, RabbitMQ) is not a reason to introduce something. | **Standard** (ADR-011) |
| Small, well-known utility libraries still need a short justification in the pull request. | **Proposed** |

---

## 2. Dependency management

| Rule | Status |
|---|---|
| Gradle with Groovy DSL (`build.gradle`), always run through the wrapper (`./gradlew`). | **Standard** (ADR-002) |
| Java toolchain declared in `build.gradle` (`JavaLanguageVersion.of(25)`). | **Standard** |
| Versions of Spring-managed dependencies come from the Spring Boot BOM (`io.spring.dependency-management` plugin); do not write versions on individual dependencies. | **Proposed** (as in `ms-user`) |
| A newer patch or minor release of a BOM-managed library (e.g. a security fix) is taken by overriding the BOM **property** in `build.gradle` (`ext['postgresql.version'] = '42.7.15'`), with a comment giving the Spring Boot default. Remove the override once Spring Boot ships that version or a newer one. Run the full build and start the application after every override. | **Standard** (owner decision: `ms-user` overrides Tomcat, Jackson, Hibernate ORM, Hibernate Validator, PostgreSQL JDBC, Logback and Mockito) |
| Overrides stay within the major version Spring Boot manages (e.g. Jackson 3.1.x, not a jump the BOM was not tested with), unless an ADR says otherwise. | **Proposed** |
| Use Spring Boot starters where they exist (e.g. `spring-boot-starter-liquibase`). | **Proposed** |
| Only add dependencies that are used. | **Standard** — **ms-user deviation:** `testcontainers-junit-jupiter` is declared but not used |
| `group = 'com.commercex'`, `rootProject.name = 'ms-<domain>'`. | **Proposed** (as in `ms-user`) |
| Dependency updates arrive as Dependabot pull requests (Gradle and GitHub Actions, weekly) and are never merged automatically. | **Standard** (ADR-021) |
| Runtime dependencies must have a license from the allowlist `config/license/allowed-licenses.json` (`./gradlew checkLicense`, part of `build`). | **Standard** (check); **Proposed** (allowlist) — see [Git, CI/CD and quality standards](git-and-ci-standards.md#5-security) |
| A new dependency must not bring a known HIGH or CRITICAL vulnerability (Dependency review on every pull request). | **Standard** (ADR-021) |
| How several services share build configuration (Gradle multi-project, separate builds) | **Not yet standardized** (depends on repository layout) |

---

## 3. Security

### Passwords

| Rule | Status |
|---|---|
| Never store plain-text passwords. Store only BCrypt hashes (`BCryptPasswordEncoder`). | **Standard** (ADR-008) |
| Hash in the service layer, before the entity is saved; mappers never handle passwords. | **Standard** |
| Validate the password length in **bytes** (max 72, BCrypt's limit), not only in characters. | **Standard** (ADR-008) |
| Never return a password or password hash in any response. Response DTOs simply do not have such a field. | **Standard** (*Phase 1 brief*) |
| Never log passwords or hashes; entities holding a password have no generated `toString`. | **Standard** |
| Inject `PasswordEncoder` (interface), not `BCryptPasswordEncoder`. | **Proposed** |

### Authentication and authorization

| Rule | Status |
|---|---|
| Currently **no** service authenticates requests. Do not add Spring Security, JWT or ad-hoc auth checks (e.g. header checks) without a decision. | **Standard** (*Phase 1 brief*, ADR-008) |
| Only `spring-security-crypto` may be used until authentication is designed. | **Standard** (ADR-008) |
| Design of authentication/authorization (role of `ms-auth`, JWT or other tokens, how services validate tokens, roles/permissions, who owns credentials) | **Not yet standardized** |

When this is designed, the ADR must at least answer: which service issues tokens, which
service stores credentials (today `ms-user` stores the hash), how other services verify
requests, how roles are represented, and how user status (`BLOCKED`) is enforced.

### Secrets

| Rule | Status |
|---|---|
| No secrets in source code, `application.yml` defaults, tests, documentation or commit history. | **Standard** (ADR-009) |
| Secrets come from environment variables; locally from a git-ignored `.env`. | **Standard** (ADR-009) |
| `.env.example` contains only placeholders (e.g. `change-me`). | **Standard** |
| `.env` and `.env.*` are git-ignored (except `.env.example`). | **Standard** |
| Every pull request and push is scanned for secrets (Gitleaks in CI, GitHub secret scanning); findings are redacted in logs. A leaked secret is rotated, not only deleted. | **Standard** (ADR-021) |
| Production secret management (vault, orchestrator secrets) | **Not yet standardized** |

### Sensitive data

| Rule | Status |
|---|---|
| Error responses never contain stack traces, SQL, class names or database messages. | **Standard** (*Phase 1 brief*) |
| Error messages and logs do not echo personal data (emails, usernames, phone numbers) back. | **Standard** (*ms-user review*) |
| Databases are reachable only from the local machine during development (bound to `127.0.0.1`). | **Standard** (*ms-user review*) |

---

## 4. Docker and configuration

### Configuration files

| Rule | Status |
|---|---|
| Configuration in `src/main/resources/application.yml` (YAML, not `.properties`). | **Proposed** (as in `ms-user`) |
| Environment-specific values via `${ENV_VAR}` / `${ENV_VAR:default}` placeholders. | **Standard** (ADR-009) |
| No Spring profiles are used; environments differ only in environment variables. | **Proposed** (as in `ms-user`) |
| `spring.jpa.open-in-view: false` | **Standard** (*Phase 1 brief*) |
| `spring.jpa.hibernate.ddl-auto: validate` | **Standard** (ADR-004) |
| `spring.application.name` equals the service name (`ms-user`). | **Proposed** |
| `.env` is imported via `spring.config.import: optional:file:.env[.properties]`. | **Proposed** (ADR-017) |

### Environment variables

| Rule | Status |
|---|---|
| Names are `UPPER_SNAKE_CASE`. | **Standard** |
| Database settings use exactly: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`. Docker Compose and the application read the same variables. | **Standard** (ADR-009) |
| HTTP port: `SERVER_PORT`. | **Proposed** |
| Log file: `LOG_FILE` (empty = console only). Local ELK stack: `ELASTIC_PASSWORD`, `KIBANA_PASSWORD`, `ELASTIC_PORT`, `KIBANA_PORT`. | **Standard** (ADR-019) |
| Every variable a service reads is listed in its `.env.example` with a safe example value. | **Standard** |
| `.env` is listed in `.gitignore`. | **Standard** |

### Docker Compose

| Rule | Status |
|---|---|
| Each service has a `compose.yaml` that starts **only its own infrastructure** (e.g. its PostgreSQL). The application itself is not containerized yet. | **Proposed** (as in `ms-user`) |
| Compose project name = service name (`name: ms-user`). | **Proposed** |
| Database container name: `ms-<domain>-postgres`. | **Proposed** |
| Persistent named volume: `ms-<domain>-postgres-data`, with a fixed `name:` and mounted at `/var/lib/postgresql` (PostgreSQL 18+ layout). | **Proposed** |
| PostgreSQL image: `postgres:19-alpine` — the same image in Compose and in Testcontainers. | **Standard** (ADR-002) / **Proposed** (Alpine variant) |
| Required variables use `${VAR:?message}` so Compose fails clearly when they are missing. | **Proposed** |
| Ports are published on `127.0.0.1` only. | **Standard** (*ms-user review*) |
| A `healthcheck` (`pg_isready`) is defined so `docker compose up -d --wait` works. | **Proposed** |
| The optional local log stack (Elasticsearch, Logstash, Kibana) is in a separate `compose.elk.yaml` (project `ms-<domain>-elk`, containers `ms-<domain>-elasticsearch` / `-logstash` / `-kibana`), not in `compose.yaml`. Security on, ports on `127.0.0.1`. | **Standard** (ADR-019) |
| Where shared infrastructure (e.g. one ELK stack for all services) lives once there are several services | **Not yet standardized** (decided with the repository layout) |
| Dockerfile for services, container registry, deployment | **Not yet standardized** |

### Port management

**Not yet standardized.** `ms-user` uses HTTP port `8080` and database port `5432` by default
(overridable via `SERVER_PORT` / `DB_PORT`). Once a second service exists, both cannot use
the defaults at the same time on one machine.

**Proposed** scheme, to be confirmed before `ms-auth` is created:

| Service | HTTP (`SERVER_PORT`) | PostgreSQL (`DB_PORT`) |
|---|---|---|
| `ms-user` | 8081 | 5433 |
| next services | 8082, 8083, ... | 5434, 5435, ... |

(Adopting it would change `ms-user`'s defaults from 8080/5432; nothing has been changed.)

---

## 5. Documentation

| Rule | Status |
|---|---|
| Each service has `docs/services/ms-<domain>/` with the same structure as [`ms-user`'s docs](../services/ms-user/README.md) (README, architecture, api, technical, development). | **Proposed** |
| Documentation describes what exists; planned features are marked as planned or listed as limitations. | **Standard** (*Standards brief*) |
| Code changes that alter behaviour, API, schema or configuration update the docs in the same change. | **Standard** (*Standards brief*) |
| Architectural decisions are recorded in [architecture-decisions.md](../architecture/architecture-decisions.md). | **Standard** |
| Mermaid is used for diagrams. | **Proposed** |

---

## 6. Checklist: creating a new service

Before writing code:

- [ ] Responsibility and boundaries agreed and added to the [service catalog](../architecture/service-catalog.md).
- [ ] Open questions that affect the service decided: repository layout, package root
      ([ADR-018](../architecture/architecture-decisions.md#adr-018-java-package-root-for-services)),
      local ports, and — if it talks to other services — the communication style.
- [ ] Existing services inspected (`ms-user` is the reference implementation).

While building:

- [ ] Same stack and build setup as `ms-user` ([ADR-002](../architecture/architecture-decisions.md#adr-002-baseline-technology-stack)).
- [ ] Package structure and naming per [coding conventions](coding-conventions.md).
- [ ] Endpoints per [API standards](api-standards.md); collection endpoints paginated.
- [ ] Own database, Liquibase changelogs, `ddl-auto: validate` per [database standards](database-standards.md).
- [ ] Exceptions and error responses per [error handling standards](error-handling-standards.md).
- [ ] Unit, web-layer and integration tests per [testing standards](testing-standards.md).
- [ ] `compose.yaml`, `.env.example`, `.gitignore` entry for `.env`.
- [ ] Spotless, Checkstyle (`config/checkstyle/`), JaCoCo threshold and license check
      configured as in `ms-user` ([Git, CI/CD and quality standards](git-and-ci-standards.md#4-build-and-code-quality)),
      and the CI workflows extended to the new service (how depends on the repository layout).
- [ ] No secrets committed.

Before finishing:

- [ ] `./gradlew build` passes.
- [ ] `docs/services/ms-<domain>/` written; service catalog updated.
- [ ] Every deviation from these standards documented.
