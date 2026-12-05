# Configuration

## Overview

| File | Purpose | Committed to git? |
|---|---|---|
| `src/main/resources/application.yml` | Spring Boot configuration (the only one) | yes |
| `.env.example` | Template listing all environment variables | yes |
| `.env` | Your local values, including the database password | **no** (git-ignored) |
| `compose.yaml` | Local PostgreSQL container | yes |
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

server:
  port: ${SERVER_PORT:8080}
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
| `server.port` | `${SERVER_PORT:8080}` | HTTP port. |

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
```

Copy it to `.env` and replace `change-me` with a password of your choice.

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
