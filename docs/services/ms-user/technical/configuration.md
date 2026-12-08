# Configuration

## Overview

| File | Purpose | Committed to git? |
|---|---|---|
| `src/main/resources/application.yml` | Spring Boot configuration (the only one) | yes |
| `.env.example` | Template listing all environment variables | yes |
| `.env` | Your local values, including the database password | **no** (git-ignored) |
| `compose.yaml` | Local PostgreSQL container | yes |
| `compose.elk.yaml` | Optional local log stack: Elasticsearch, Logstash, Kibana (see [Logging and the ELK stack](#logging-and-the-elk-stack)) | yes |
| `elk/logstash/pipeline/ms-user.conf` | Logstash pipeline: reads the log file, writes to Elasticsearch | yes |
| `elk/kibana/ms-user-dashboard.ndjson` | Kibana saved objects: data view, charts and the "ms-user — Logs" dashboard | yes |
| `logs/` | Log file written when `LOG_FILE` is set | **no** (git-ignored) |
| `build.gradle` / `settings.gradle` | Build and dependencies | yes |

**Profiles:** there are **no profile-specific files** (`application-dev.yml`,
`application-prod.yml`, ...) and no profile is activated. Every environment uses the same
`application.yml`, and environments differ only in their **environment variables**. This
keeps one source of truth and follows the
[twelve-factor](https://12factor.net/config) approach: configuration that changes between
environments lives in the environment, not in the code.

## `application.yml`

```yaml
spring:
  application:
    name: ms-user

  config:
    import: optional:file:.env[.properties]

  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:ms_user}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
    hikari:
      maximum-pool-size: 10
      connection-timeout: 10000

  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate

  liquibase:
    change-log: classpath:db/changelog/db.changelog-master.yaml

  data:
    web:
      pageable:
        max-page-size: 100

server:
  port: ${SERVER_PORT:8080}

logging:
  file:
    name: ${LOG_FILE:}
  structured:
    format:
      file: ecs
  pattern:
    correlation: "%replace([%X{http.request.id}] ){'^\\[\\] $', ''}"
```

(Comments removed for brevity; the real file explains each setting.)

`${NAME:default}` means "use environment variable `NAME`, or `default` if it is not set".
`${NAME}` without a default means the value **must** be provided.

### Property reference

| Property | Value | Why |
|---|---|---|
| `spring.application.name` | `ms-user` | Shown in every log line (`[ms-user]`). |
| `spring.config.import` | `optional:file:.env[.properties]` | Loads `.env` from the **current working directory** as a properties file, so the app and Docker Compose share one file. `optional:` means a missing file is not an error. |
| `spring.datasource.url` | built from `DB_HOST`, `DB_PORT`, `DB_NAME` | JDBC connection string to PostgreSQL. |
| `spring.datasource.username` | `${DB_USERNAME}` | No default. |
| `spring.datasource.password` | `${DB_PASSWORD}` | **No default on purpose**: a password must never be in the code. |
| `spring.datasource.hikari.maximum-pool-size` | `10` | At most 10 open database connections. |
| `spring.datasource.hikari.connection-timeout` | `10000` (ms) | Wait at most 10 s for a connection; then the request fails with `500`. |
| `spring.jpa.open-in-view` | `false` | The database session ends with the service transaction. Prevents hidden queries from the web layer and holding connections during response rendering. |
| `spring.jpa.hibernate.ddl-auto` | `validate` | Hibernate checks that entities match the tables but **never changes the schema**; Liquibase does that. |
| `spring.liquibase.change-log` | `classpath:db/changelog/db.changelog-master.yaml` | Entry point for migrations. |
| `spring.data.web.pageable.max-page-size` | `100` | Largest page `GET /api/v1/users` returns; a larger `?size=` is reduced to 100 ([ADR-022](../../../architecture/architecture-decisions.md#adr-022-paged-collection-endpoints)). The defaults (`size=20`, `sort=createdAt,desc`) are set on the controller with `@PageableDefault`. |
| `server.port` | `${SERVER_PORT:8080}` | HTTP port. |
| `logging.file.name` | `${LOG_FILE:}` | Empty by default: logs go to the console only. When set, the application **also** writes a log file (Spring Boot rotates it at 10 MB and keeps 7 days). |
| `logging.structured.format.file` | `ecs` | The log file is JSON in [Elastic Common Schema](https://www.elastic.co/docs/reference/ecs) (one JSON object per line), built into Spring Boot. The console stays plain text. |
| `logging.pattern.correlation` | `%replace([%X{http.request.id}] ){...}` | Console only: puts the request id in square brackets before the logger name (`[3f2a…] c.c.common.web.RequestLoggingFilter : GET /api/v1/users -> 200 (6 ms)`). Lines outside a request (startup) get nothing. |

Everything not listed uses Spring Boot's defaults (e.g. SQL logging is off, log level
`INFO`).

## Environment variables

| Variable | Used by | Default (app) | Example | Description |
|---|---|---|---|---|
| `DB_HOST` | app | `localhost` | `localhost` | PostgreSQL host |
| `DB_PORT` | app, Compose | `5432` | `5432` | PostgreSQL port (Compose publishes the container on this port) |
| `DB_NAME` | app, Compose | `ms_user` | `ms_user` | Database name |
| `DB_USERNAME` | app, Compose | — (required) | `ms_user` | Database user |
| `DB_PASSWORD` | app, Compose | — (required) | `change-me` | Database password |
| `SERVER_PORT` | app | `8080` | `8080` | HTTP port of the service |
| `LOG_FILE` | app | empty (no file) | `logs/ms-user.log` | Path of the ECS JSON log file. Set it to send logs to the ELK stack. Ignored by the tests. |
| `ELASTIC_PASSWORD` | ELK Compose | — (required for ELK) | `change-me` | Password of the Elasticsearch superuser `elastic`; also the Kibana login. Logstash uses it to write. |
| `KIBANA_PASSWORD` | ELK Compose | — (required for ELK) | `change-me-too` | Password Kibana uses internally (user `kibana_system`). |
| `ELASTIC_PORT` | ELK Compose | `9200` | `9200` | Port Elasticsearch is published on |
| `KIBANA_PORT` | ELK Compose | `5601` | `5601` | Port Kibana is published on |

Docker Compose uses the same `DB_*` variables to **create** the database and user, and the
application uses them to **connect**. With one set of variables they cannot drift apart.

**Why `ms_user` with an underscore** while the service is called `ms-user`? In PostgreSQL a
name containing `-` must be quoted (`"ms-user"`) in every SQL statement. An underscore
avoids that.

### `.env.example`

```properties
DB_HOST=localhost
DB_PORT=5432
DB_NAME=ms_user
DB_USERNAME=ms_user
DB_PASSWORD=change-me

SERVER_PORT=8080

LOG_FILE=

ELASTIC_PASSWORD=change-me
KIBANA_PASSWORD=change-me-too
ELASTIC_PORT=9200
KIBANA_PORT=5601
```

Copy it to `.env` and replace the `change-me` values with passwords of your choice (the
Elasticsearch passwords need at least 6 characters). The ELK variables are only needed if
you start the [ELK stack](#logging-and-the-elk-stack).

### Precedence

When the same variable is defined in several places, Spring Boot uses this order (highest
first):

1. Command-line arguments (`--server.port=9090`)
2. Real OS environment variables (`DB_PASSWORD=... ./gradlew bootRun`)
3. Values from `.env` (via `spring.config.import`)
4. Defaults inside `application.yml` (`${DB_HOST:localhost}`)

So in CI or production you set real environment variables and no `.env` file is needed.

> **Working directory matters.** `.env` is looked up relative to the directory the
> application is started from. `./gradlew bootRun` from the project root finds it. Starting
> the jar from another folder does not, and startup then fails with
> `password authentication failed for user "${DB_USERNAME}"`. See
> [Troubleshooting](../development/local-setup.md#troubleshooting).

## Database credentials management

| Rule | How it is enforced |
|---|---|
| No password in source code | `application.yml` has no default for `DB_PASSWORD`; `.env.example` contains only the placeholder `change-me`. |
| Local secrets stay local | `.env` is listed in `.gitignore`. |
| Production secrets | Must be provided as environment variables (or a secret manager that sets them). Nothing for this exists in the repository yet. |
| Tests need no secrets | Integration tests start their own database container with generated credentials (see [Testing](testing.md)). |

## Docker Compose

`compose.yaml` runs **only PostgreSQL**. The application is not containerized.

```yaml
name: ms-user

services:
  postgres:
    image: postgres:19-alpine
    container_name: ms-user-postgres
    restart: unless-stopped
    environment:
      POSTGRES_DB: ${DB_NAME:?DB_NAME is required}
      POSTGRES_USER: ${DB_USERNAME:?DB_USERNAME is required}
      POSTGRES_PASSWORD: ${DB_PASSWORD:?DB_PASSWORD is required}
    ports:
      - "127.0.0.1:${DB_PORT:-5432}:5432"
    volumes:
      - ms-user-postgres-data:/var/lib/postgresql
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U $${POSTGRES_USER} -d $${POSTGRES_DB}"]
      interval: 10s
      timeout: 5s
      retries: 5

volumes:
  ms-user-postgres-data:
    name: ms-user-postgres-data
```

| Setting | Explanation |
|---|---|
| `image: postgres:19-alpine` | PostgreSQL 19 on a small Alpine Linux base. Tests use the same image. |
| `restart: unless-stopped` | The container restarts with Docker Desktop unless you stopped it yourself. |
| `${DB_NAME:?...}` | Compose refuses to start with a clear error if the variable is missing. |
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | Used **only on the first start**, when the data volume is empty, to create the database and user. Changing them later has no effect on an existing volume. |
| `127.0.0.1:${DB_PORT}:5432` | Publishes the database only on this machine's loopback address, so it is not reachable from the local network. |
| Named volume `ms-user-postgres-data`, mounted at `/var/lib/postgresql` | Since PostgreSQL 18 the image stores its data in a version-specific folder (`/var/lib/postgresql/19/docker`), so the volume is mounted at the parent folder. Data survives `docker compose down` and container re-creation. Only `docker compose down -v` deletes it. |
| `healthcheck` | `pg_isready` reports when PostgreSQL accepts connections; `docker compose up -d --wait` waits for it. |

> **Changing the PostgreSQL major version** (for example 19 → 20): a data volume created by
> one major version cannot be opened by another. With data you want to keep, export it
> first (`pg_dump`), start the new version with a fresh volume, and import it again. For a
> purely local database, `docker compose down -v` and a restart is enough: Liquibase
> recreates the schema (all data is lost).

## Logging and the ELK stack

The application always logs plain text to the console. For searching logs in Kibana there
is an **optional** local ELK stack (Elasticsearch, Logstash, Kibana) in a separate Compose
file, `compose.elk.yaml`, so `docker compose up` still starts only PostgreSQL. Decision and
alternatives: [ADR-019](../../../architecture/architecture-decisions.md#adr-019-local-log-stack-elk-with-ecs-json-log-files).

```mermaid
flowchart LR
    app["ms-user<br/>(./gradlew bootRun)"] -- "ECS JSON lines<br/>LOG_FILE=logs/ms-user.log" --> file[("logs/ms-user.log")]
    file -- "file input<br/>(read-only mount)" --> ls["Logstash"]
    ls -- "data stream<br/>logs-ms_user-default" --> es[("Elasticsearch")]
    kb["Kibana<br/>localhost:5601"] --> es
```

| Component | Container | Image | Port (`127.0.0.1` only) | Data volume |
|---|---|---|---|---|
| Elasticsearch | `ms-user-elasticsearch` | `elasticsearch:9.5.7` | `ELASTIC_PORT` (9200) | `ms-user-elasticsearch-data` |
| Logstash | `ms-user-logstash` | `logstash:9.5.7` | — | `ms-user-logstash-data` (read position) |
| Kibana | `ms-user-kibana` | `kibana:9.5.7` | `KIBANA_PORT` (5601) | `ms-user-kibana-data` |
| Setup job | `ms-user-elasticsearch-setup` | `elasticsearch:9.5.7` | — | — |
| Dashboard import job | `ms-user-kibana-setup` | `elasticsearch:9.5.7` (only its `curl` is used) | — | — |

All images come from `docker.elastic.co`. The Compose project is `ms-user-elk`, separate
from `ms-user`, so the two files do not see each other's containers as orphans.

| Setting | Explanation |
|---|---|
| `discovery.type: single-node` | One local node; no cluster formation. |
| Security on, TLS off | Elasticsearch and Kibana require a login (user `elastic`, password `ELASTIC_PASSWORD`). TLS is disabled because the ports are published on `127.0.0.1` only. **Local development only.** |
| `elasticsearch-setup` | One-off job: sets the password of the built-in user `kibana_system` (`KIBANA_PASSWORD`), which Kibana uses to connect. Kibana starts only after it succeeded. |
| `kibana-setup` | One-off job after Kibana is healthy: imports `elk/kibana/ms-user-dashboard.ndjson` and sets Kibana's home page to the dashboard, the default data view to `logs-ms_user-*` and the default time range to the last 24 hours. See [Kibana dashboard](#kibana-dashboard). |
| `ES_JAVA_OPTS: -Xms1g -Xmx1g`, `LS_JAVA_OPTS: -Xms256m -Xmx256m` | Memory limits. The whole stack needs roughly 2–3 GB of Docker memory. |
| `./logs:/var/log/ms-user:ro` | Logstash reads the application's log folder, read-only. |
| Logstash pipeline (`elk/logstash/pipeline/ms-user.conf`) | `file` input with the `json` codec; removes the fields Logstash adds itself (`event.original`, `host`, `@version`); writes to the data stream **`logs-ms_user-default`** as user `elastic`. Logstash remembers its read position (sincedb), so restarts do not import lines twice. |
| Healthchecks | Elasticsearch (cluster status green/yellow) and Kibana (`/api/status`), so `--wait` returns when the stack is usable. |

**What a log line looks like** in `logs/ms-user.log` (one line, formatted here):

```json
{
  "@timestamp": "2026-12-05T21:47:51.483664800Z",
  "log": { "level": "INFO", "logger": "com.commercex.MsUserApplication" },
  "process": { "pid": 1916, "thread": { "name": "main" } },
  "service": { "name": "ms-user" },
  "message": "Started MsUserApplication in 6.461 seconds (process running for 6.854)",
  "ecs": { "version": "8.11" }
}
```

`service.name` comes from `spring.application.name`. Exceptions logged at `ERROR` carry the
stack trace in `error.stack_trace`.

**What is logged** ([ADR-020](../../../architecture/architecture-decisions.md#adr-020-request-ids-and-request-logging), [error handling standards](../../../standards/error-handling-standards.md#5-logging)):

| What | Level | Written by | Example message | ECS fields |
|---|---|---|---|---|
| Every request | `INFO` | `common.web.RequestLoggingFilter`, after the response | `POST /api/v1/users -> 201 (35 ms)` | `http.request.method`, `url.path`, `http.response.status_code`, `event.duration` (ns) |
| User created / updated / deleted | `INFO` | `UserServiceImpl`, after the transaction committed | `User updated: id=…, status=BLOCKED` | `user.id` |
| Database constraint violation | `WARN` | `GlobalExceptionHandler` | `Data integrity violation on constraint 'uk_users_email'` | — |
| Unexpected error (`500`) | `ERROR` | `GlobalExceptionHandler` | `Unexpected error` | `error.stack_trace` |

Every line written while a request is handled also has `http.request.id`: the value of the
`X-Request-Id` request header if it is 1–64 letters, digits, `-` or `_`, otherwise a new
UUID. The same id is returned in the `X-Request-Id` response header, so a log search for
`http.request.id : "<id>"` shows everything one request did:

```json
{
  "@timestamp": "2026-12-05T23:15:02.340168400Z",
  "log": { "level": "INFO", "logger": "com.commercex.common.web.RequestLoggingFilter" },
  "service": { "name": "ms-user" },
  "message": "POST /api/v1/users -> 201 (488 ms)",
  "http": { "request": { "id": "demo-req-1", "method": "POST" }, "response": { "status_code": 201 } },
  "url": { "path": "/api/v1/users" },
  "event": { "duration": 488522900 },
  "ecs": { "version": "8.11" }
}
```

Never logged: passwords, hashes, names, email addresses, phone numbers, request bodies,
query strings, headers or client IPs. Control characters in the method and path (e.g. a line
break in a crafted URL) are replaced by `_`, so a client cannot forge extra log lines.
Expected client errors (`400`/`404`/`409`) have no
exception log, only the request line with their status. This matters because everything in
the file becomes searchable in Kibana.

**Tests** never write the log file: `build.gradle` sets `LOG_FILE` to an empty value for the
`test` task, which overrides `.env`. Otherwise test runs and their deliberate errors would
appear in Kibana next to real logs.

### Kibana dashboard

Kibana opens on the dashboard **ms-user — Logs**, imported from
`elk/kibana/ms-user-dashboard.ndjson` by the `kibana-setup` job. Titles are in English;
each chart has an Azerbaijani explanation in its ⓘ tooltip, and a guide panel explains the
whole dashboard in Azerbaijani.

| Panel | Shows | Built on |
|---|---|---|
| Total logs | Number of log lines in the time range | count |
| Errors and warnings | Number of `ERROR` and `WARN` lines (0 is the normal state) | count, filter `log.level : ("ERROR" or "WARN")` |
| Log levels | Share of each level (donut) | `log.level` |
| Logs over time (by level) | Log lines per time interval, stacked by level | `@timestamp`, `log.level` |
| Top loggers | The 10 loggers (classes) that write the most | `log.logger` |
| Requests by status code | Requests per time interval, stacked by HTTP status | `http.response.status_code` |
| Average response time (ms) | Mean request duration | average of `event.duration` (the data view formats nanoseconds as milliseconds) |
| ms-user logs | Latest log lines: time, level, request id, logger, message | saved search |
| Bələdçi (Azərbaycanca) | What the dashboard shows, what is logged, how to find one request | markdown |

The time range is the last 24 hours and the dashboard refreshes every 30 seconds.
`ERROR`/`WARN` appear only for unexpected errors and constraint violations.

**Changing the dashboard.** The job runs on every `docker compose -f compose.elk.yaml up` and
**overwrites** these objects, so a change made only in Kibana is lost on the next start. To
keep a change, edit in Kibana and export it back into the file:

```bash
curl -s -u "elastic:$ELASTIC_PASSWORD" -H "kbn-xsrf: true" -H "Content-Type: application/json" \
  -X POST "http://localhost:5601/api/saved_objects/_export" \
  -d '{"objects":[{"type":"dashboard","id":"ms-user-logs-dashboard"}],"includeReferencesDeep":true,"excludeExportDetails":true}' \
  > elk/kibana/ms-user-dashboard.ndjson
```

The object ids are fixed (`ms-user-logs-dashboard`, `ms-user-logs-data-view`, …), so the
import replaces the objects instead of creating copies. A new chart must be added to the
dashboard before exporting, otherwise it is not in the file. The file contains no passwords;
check that before committing it.

How to start and use the stack: [Local setup → Logs in Kibana](../development/local-setup.md#9-optional-logs-in-kibana-elk).

## Password hashing configuration

`common.config.PasswordEncoderConfig` defines a single bean:

```java
@Bean
public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
}
```

- Algorithm: **BCrypt**, default strength (cost factor) **10** — hashes start with `$2a$10$`.
- Only the `spring-security-crypto` library is on the classpath. It provides the encoder
  but **not** Spring Security's filters, login or access control, so adding it does not
  secure any endpoint.
- The service depends on the `PasswordEncoder` interface, so the algorithm could be
  changed in this one place.

## Build configuration

| Setting | Value |
|---|---|
| Project name (`settings.gradle`) | `ms-user` |
| Group / version | `com.commercex` / `0.0.1-SNAPSHOT` |
| Java toolchain | 25 — Gradle uses (or locates) a JDK 25 for compiling and testing |
| Executable jar | `build/libs/ms-user-0.0.1-SNAPSHOT.jar` |
| Gradle | 9.9.2 via the wrapper (`./gradlew`); no separate Gradle installation needed |

### Dependency versions

Spring Boot 4.2.0 chooses the versions of almost all libraries through its BOM, so
`build.gradle` lists dependencies without versions. For seven libraries a newer release is
used than Spring Boot 4.2.0 ships with, by overriding the BOM property:

```groovy
ext['tomcat.version'] = '11.0.29'                       // Boot 4.2.0: 11.0.27
ext['jackson-bom.version'] = '3.1.9'                    // Boot 4.2.0: 3.1.8
ext['hibernate.version'] = '7.4.17.Final'               // Boot 4.2.0: 7.4.15.Final
ext['postgresql.version'] = '42.7.15'                   // Boot 4.2.0: 42.7.14 (security fix)
ext['hibernate-validator.version'] = '9.2.0.Final'      // Boot 4.2.0: 9.1.6.Final (minor upgrade)
ext['logback.version'] = '1.6.8'                        // Boot 4.2.0: 1.6.6
ext['mockito.version'] = '5.25.0'                       // Boot 4.2.0: 5.24.0
```

A property changes every module of that library together (e.g. `jackson-bom.version` moves
`jackson-core` and `jackson-databind`). When Spring Boot is upgraded, delete each override
whose version the new Spring Boot already manages (or exceeds). See the
[dependency management standard](../../../standards/engineering-standards.md#2-dependency-management).

Check which version is actually used:

```bash
./gradlew dependencies --configuration runtimeClasspath | grep hibernate-core
# org.hibernate.orm:hibernate-core:7.4.15.Final -> 7.4.17.Final
```
