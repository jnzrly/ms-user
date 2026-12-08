# ms-user

The **user management service** of CommerceX, an e-commerce platform that is built step by
step and will later move to microservices and event-driven architecture.

**Current phase: Phase 1, project foundation and User Management.**

> **Documentation:**
> - [`docs/`](docs/README.md) — CommerceX architecture, decisions (ADRs) and the engineering
>   standards for all services.
> - [`docs/services/ms-user/`](docs/services/ms-user/README.md) — this service: API reference,
>   configuration, migrations, testing and a step-by-step local setup guide.
> - [Confluence](https://javadnazirli24.atlassian.net/wiki/spaces/SD/overview) — the same
>   documentation in Confluence, plus plain-language explanations in Azerbaijani. The
>   `docs/` folder stays the source of truth.

| | |
|---|---|
| Language | Java 25 |
| Framework | Spring Boot 4.2 (Web MVC, Data JPA, Validation) |
| Database | PostgreSQL 19 (Docker), schema managed by Liquibase |
| Build | Gradle (Groovy DSL), via the included wrapper |
| Tests | JUnit 6, Mockito, MockMvc, Testcontainers |

## Project structure

```text
com.commercex
├── common                  shared by all modules, no business logic
│   ├── config              PasswordEncoderConfig (BCrypt)
│   ├── validation          @MaxBytes (byte-length limit, e.g. for BCrypt passwords)
│   ├── web                 RequestLoggingFilter: X-Request-Id, one log line per request
│   └── exception           GlobalExceptionHandler, NotFoundException, ConflictException, BadRequestException
├── user                    the User Management module
│   ├── controller          REST endpoints (HTTP only)
│   ├── service / impl      business rules and transactions
│   ├── repository          Spring Data JPA
│   ├── entity              User, UserStatus
│   ├── dto/request|response   API contracts (Java records)
│   ├── mapper              DTO <-> entity
│   └── exception           UserNotFoundException, DuplicateUsername/EmailException
└── MsUserApplication.java

src/main/resources
├── application.yml
└── db/changelog
    ├── db.changelog-master.yaml        includes every change file, in order
    └── changes/001-create-users-table.yaml
```

**Module rule:** a module only talks to another module through its `service` interface and
DTOs, never through its repository or entities. That is what makes extracting a module into
its own service possible later.

## Prerequisites

- JDK 25. Gradle uses a Java 25 toolchain; if Gradle can't find one, set `JAVA_HOME` to a JDK 25.
- Docker Desktop (for PostgreSQL and the integration tests)

## Running locally

```bash
# 1. Create your local config and set a real password in it (.env is git-ignored)
cp .env.example .env

# 2. Start PostgreSQL (data is kept in the named volume ms-user-postgres-data; database and user: ms_user)
docker compose up -d

# 3. Run the application (Liquibase creates or updates the schema on startup)
./gradlew bootRun          # Windows: gradlew.bat bootRun
```

The app reads `.env` itself (`spring.config.import` in `application.yml`), so the same file
configures both Docker Compose and Spring Boot. Real environment variables override `.env`,
which is how you'd configure the app in CI or production.

If port 5432 is already in use, set `DB_PORT` in `.env` to another port, for example 5433.
PostgreSQL is only reachable from this machine (it is bound to `127.0.0.1`).

Useful commands:

```bash
docker compose ps                     # container status / health
docker compose logs -f postgres       # database logs
docker compose down                   # stop (data is kept)
docker compose down -v                # stop AND delete the data volume
./gradlew build                       # compile + all tests (Docker must be running)
```

**Optional: logs in Kibana.** Set `LOG_FILE=logs/ms-user.log`, `ELASTIC_PASSWORD` and
`KIBANA_PASSWORD` in `.env`, run `docker compose -f compose.elk.yaml up -d --wait`, restart
the app and open <http://localhost:5601> (user `elastic`): Kibana opens on the ready-made
**ms-user — Logs** dashboard. Details:
[Local setup → Logs in Kibana](docs/services/ms-user/development/local-setup.md#9-optional-logs-in-kibana-elk).

## Tests

| Test | Kind | What it covers |
|---|---|---|
| Component tests (`UserMapperTest`, `UserRequestValidationTest`, `GlobalExceptionHandlerTest`, `RequestLoggingFilterTest`, …) | unit | each class on its own: mapping, normalization, every validation limit, entity callbacks, error handling, request id and request log |
| `UserServiceImplTest` | unit (Mockito) | business rules: uniqueness, hashing, not found |
| `UserControllerTest` | web slice (`@WebMvcTest`) | status codes, validation errors, error format |
| `UserApiIntegrationTest` | integration (Testcontainers) | full HTTP → DB flow on real PostgreSQL + Liquibase |

Integration tests start their own throwaway PostgreSQL container. They don't use `.env`
and never touch your local database.

## API

Base URL: `http://localhost:8080/api/v1/users`

| Method | Path | Success | Errors |
|---|---|---|---|
| POST | `/api/v1/users` | 201 + `Location` header | 400 validation, 409 duplicate |
| GET | `/api/v1/users` | 200 | |
| GET | `/api/v1/users/{id}` | 200 | 400 bad UUID, 404 |
| PUT | `/api/v1/users/{id}` | 200 | 400, 404, 409 |
| DELETE | `/api/v1/users/{id}` | 204 | 404 |

### Create a user

```bash
curl -i -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"firstName":"Aysel","lastName":"Mammadova","username":"aysel.m",
       "email":"Aysel@Example.com","password":"Str0ngPass!","phoneNumber":"+994501234567"}'
```

```http
HTTP/1.1 201
Location: http://localhost:8080/api/v1/users/72994499-c7f2-4769-956c-42c19a842be7

{"id":"72994499-c7f2-4769-956c-42c19a842be7","firstName":"Aysel","lastName":"Mammadova",
 "username":"aysel.m","email":"aysel@example.com","phoneNumber":"+994501234567",
 "status":"ACTIVE","createdAt":"2026-12-05T17:17:08.930485","updatedAt":"2026-12-05T17:17:08.930485"}
```

Email and username are normalized to lower case (`JohnDoe` and `johndoe` are the same user),
a blank `phoneNumber` is stored as `null`, and the password is stored as a BCrypt hash and
never returned. Passwords are 8 characters to 72 bytes (BCrypt's limit; letters like `ə` take 2 bytes).

`createdAt` and `updatedAt` are always UTC.

### Update a user (PUT replaces all editable fields)

```bash
curl -X PUT http://localhost:8080/api/v1/users/{id} -H "Content-Type: application/json" \
  -d '{"firstName":"Aysel","lastName":"Aliyeva","username":"aysel.a",
       "email":"aysel@example.com","phoneNumber":null,"status":"BLOCKED"}'
```

The password can't be changed through PUT. Password changes get their own endpoint
together with authentication in a later phase.

### Error format ([RFC 9457 Problem Details](https://www.rfc-editor.org/rfc/rfc9457))

```json
{"title":"Conflict","status":409,"detail":"Email is already registered","instance":"/api/v1/users"}
```

```json
{"title":"Bad Request","status":400,"detail":"Validation failed",
 "errors":{"firstName":"must not be blank","email":"must be a well-formed email address",
           "password":"must be at least 8 characters long"},
 "instance":"/api/v1/users"}
```

```json
{"title":"Not Found","status":404,"detail":"User not found with id: 72994499-...",
 "instance":"/api/v1/users/72994499-..."}
```

An unknown enum value names the field and the allowed values:

```json
{"title":"Bad Request","status":400,"detail":"Validation failed",
 "errors":{"status":"must be one of [ACTIVE, BLOCKED]"},"instance":"/api/v1/users/..."}
```

Unexpected errors return `500` with `"An unexpected error occurred"`. The details go to the
server log only.

### Request id and logs

Every response has an `X-Request-Id` header. Send your own (1–64 letters, digits, `-`, `_`)
to follow a request; otherwise the service generates a UUID. Every log line of the request
carries the id, and each request writes one line such as `POST /api/v1/users -> 201 (35 ms)`.
Creating, updating and deleting a user is logged with the user id only (no personal data).

## Database migrations

- Schema changes are **only** made with Liquibase changesets. Hibernate runs with
  `ddl-auto: validate`, so it checks the schema matches the entities but never changes it.
- Never edit a changeset that has already been applied. Add a new file
  (`002-...yaml`) and include it in `db.changelog-master.yaml`.
