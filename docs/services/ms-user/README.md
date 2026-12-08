# ms-user — User Management Service

`ms-user` is the user management service of **CommerceX**, an e-commerce platform that is
built step by step. It stores platform users and offers a REST API to create, read,
update and delete them.

> **Status:** Phase 1. The service is a single Spring Boot application with its own
> PostgreSQL database. Authentication, authorization and communication with other
> services are **not** implemented yet. See [Limitations](#current-limitations).

This folder documents the `ms-user` service only. Project-wide architecture and the
engineering standards that all services follow are in the
[CommerceX documentation](../../README.md):
[system overview](../../architecture/system-overview.md),
[architecture decisions](../../architecture/architecture-decisions.md),
[service catalog](../../architecture/service-catalog.md) and
[engineering standards](../../standards/engineering-standards.md).
Where `ms-user` does not meet a standard, the standards mark it as an *ms-user deviation*.

These documents are also in Confluence:
[ms-user · English](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197343) and
plain-language explanations in Azerbaijani in
[ms-user · Azərbaycanca](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197215).
Every file of the service is explained line by line, in Azerbaijani, in
[ms-user · Kod izahı](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197637)
(start with [Buradan başla](https://javadnazirli24.atlassian.net/wiki/spaces/SD/pages/197640)).
This folder stays the source of truth (see [Confluence](../../README.md#confluence)).

## Contents

| Area | Document | What you find there |
|---|---|---|
| Architecture | [System overview](architecture/system-overview.md) | Role in CommerceX, actors, request flow, dependencies |
| | [Project structure](architecture/project-structure.md) | Packages, layers, DTOs, mapper, exception design |
| | [Database design](architecture/database-design.md) | `users` table, constraints, ER diagram, timestamps |
| API | [User API](api/user-api.md) | Every endpoint with requests, responses and validation rules |
| | [Error handling (API)](api/error-handling.md) | Error response format and all error cases a client can see |
| Technical | [Configuration](technical/configuration.md) | `application.yml`, environment variables, Docker Compose |
| | [Database migrations](technical/database-migrations.md) | Liquibase setup, adding migrations, rollback |
| | [Exception handling (internals)](technical/exception-handling.md) | How exceptions turn into responses, how to add one |
| | [Testing](technical/testing.md) | Test types, scenarios covered, how to run, limitations |
| Development | [Local setup](development/local-setup.md) | Step-by-step: install, configure, run, troubleshoot |
| | [Development guide](development/development-guide.md) | Conventions and how-tos for changing the code |

## Business purpose

Every other part of CommerceX (orders, carts, payments, notifications) needs to know
*who* the user is. `ms-user` is the single owner of user data: names, username, email,
phone number, account status and the (hashed) password.

## Main responsibilities (implemented)

- Register users with a unique username and a unique email address.
- Store passwords only as BCrypt hashes; never return them.
- Read a single user or the list of all users.
- Update a user's profile data and account status (`ACTIVE` / `BLOCKED`).
- Delete users.
- Validate all input and return consistent, machine-readable errors
  ([RFC 9457 Problem Details](https://www.rfc-editor.org/rfc/rfc9457)).

## Technology stack

| Concern | Technology | Version |
|---|---|---|
| Language | Java | 25 |
| Framework | Spring Boot (Web MVC, Data JPA, Validation) | 4.2.0 |
| Web server | Embedded Tomcat | 11.0 |
| ORM | Hibernate | 7.4 |
| Database | PostgreSQL (Docker image `postgres:19-alpine`) | 19 |
| Schema migrations | Liquibase | 5.0 |
| Password hashing | `spring-security-crypto` (BCrypt only — not Spring Security) | 7.2 |
| JSON | Jackson | 3.1 |
| Boilerplate reduction | Lombok | managed by Spring Boot |
| Build | Gradle (Groovy DSL) via wrapper | 9.9.2 |
| Tests | JUnit 6, Mockito, AssertJ, MockMvc, Testcontainers 2 | |
| Logging | Logback; optional ECS JSON log file (Spring Boot structured logging) | managed by Spring Boot |
| Log stack (optional, local) | Elasticsearch, Logstash, Kibana in Docker (`compose.elk.yaml`) | 9.5.7 |

## Architecture at a glance

```mermaid
flowchart LR
    Client["HTTP client<br/>(curl, Postman, future services)"] -->|JSON over HTTP| Controller
    subgraph ms-user
        Controller["UserController"] --> Service["UserService"]
        Service --> Repository["UserRepository"]
    end
    Repository -->|JDBC| DB[("PostgreSQL<br/>database ms_user")]
```

A classic layered design: the controller handles HTTP, the service holds the business rules
and transactions, and the repository talks to the database. Details:
[System overview](architecture/system-overview.md) and
[Project structure](architecture/project-structure.md).

## Quick start

Prerequisites: **JDK 25** and **Docker Desktop** (with Docker Compose).

```bash
cp .env.example .env            # then set DB_PASSWORD in .env
docker compose up -d            # starts PostgreSQL
./gradlew bootRun               # Windows: gradlew.bat bootRun
```

The API is then available at `http://localhost:8080/api/v1/users`.

```bash
curl http://localhost:8080/api/v1/users
```

Step-by-step instructions and troubleshooting: [Local setup](development/local-setup.md).

### Docker setup

Docker is used for **PostgreSQL only** (`compose.yaml`). The application itself runs on
your machine with Gradle or as a jar; there is no Dockerfile for the application yet.
See [Configuration → Docker Compose](technical/configuration.md#docker-compose).

### Database configuration

The application connects to PostgreSQL using the `DB_*` environment variables, which are
usually stored in a local `.env` file. The schema is created by Liquibase on startup.
See [Configuration](technical/configuration.md) and
[Database migrations](technical/database-migrations.md).

## API reference

| Method | Path | Purpose | Success |
|---|---|---|---|
| `POST` | `/api/v1/users` | Create a user | `201 Created` |
| `GET` | `/api/v1/users` | List users, paged (`page`, `size` ≤ 100, `sort`) | `200 OK` |
| `GET` | `/api/v1/users/{id}` | Get one user | `200 OK` |
| `PUT` | `/api/v1/users/{id}` | Replace a user's editable data | `200 OK` |
| `DELETE` | `/api/v1/users/{id}` | Delete a user | `204 No Content` |

Full details: [User API](api/user-api.md). Errors: [Error handling](api/error-handling.md).

## Testing

```bash
./gradlew test        # Docker must be running (integration tests use Testcontainers)
```

156 tests: unit tests for each component (DTOs, mapper, entity, exception handler,
validator, service), controller web-layer tests and full integration tests against a real
PostgreSQL. PIT mutation testing kills 119 of 122 mutants; the other 3 are equivalent
mutants that no test can detect (see [Testing](technical/testing.md#measured-result)).
See [Testing](technical/testing.md).

## Current limitations

These are **not implemented** in the current version. They are listed so nobody mistakes
them for existing features.

| Not implemented | Consequence today |
|---|---|
| Authentication / authorization | Every endpoint is public. Anyone who can reach the service can read, change, block or delete any user. |
| Password change / password check | The password can only be set at creation. There is no endpoint to change or verify it. |
| Filtering, search | `GET /api/v1/users` is paged and sortable, but cannot be filtered (e.g. by status). |
| Index for the default sort | `created_at` has no index, so every list request sorts the whole table (fine for small tables; an index is an open question, see [ADR-022](../../architecture/architecture-decisions.md#adr-022-paged-collection-endpoints)). |
| Optimistic locking | Two simultaneous `PUT` requests on the same user: the last one wins silently. |
| Soft delete | `DELETE` removes the row permanently. |
| Health checks / metrics (Actuator) | No `/actuator/health`; `GET /actuator/health` returns `404`. |
| Dockerfile for the application | Only PostgreSQL runs in Docker. |
| Events / integration with other services | The service does not publish or consume any messages. |
| API description (OpenAPI/Swagger) | Not generated; this documentation is the API reference. |
