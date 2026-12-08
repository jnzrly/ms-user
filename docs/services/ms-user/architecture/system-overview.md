# System Overview

## What ms-user does

`ms-user` manages the users of the CommerceX platform. It is the **only** component that
stores user data, and it exposes that data through a REST API under `/api/v1/users`.

In the current version it can:

| Capability | Endpoint |
|---|---|
| Create (register) a user | `POST /api/v1/users` |
| List users, one page at a time (sortable) | `GET /api/v1/users` |
| Get a user by id | `GET /api/v1/users/{id}` |
| Replace a user's editable data, including blocking/unblocking | `PUT /api/v1/users/{id}` |
| Delete a user | `DELETE /api/v1/users/{id}` |

## Role in the CommerceX ecosystem

CommerceX is planned as a set of services. At the time of writing, **only `ms-user`
exists**; the other services below are plans, not code.

```mermaid
flowchart TB
    subgraph existing["Implemented"]
        user["ms-user<br/>user data"]
    end
    subgraph planned["Planned (not implemented)"]
        auth["ms-auth"]
        product["ms-product"]
        inventory["ms-inventory"]
        cart["ms-cart"]
        order["ms-order"]
        payment["ms-payment"]
        notification["ms-notification"]
    end
    planned -. "no integration exists yet" .- existing
```

Today `ms-user` has **no runtime connection to any other service**: it does not call other
services, and it does not publish or consume events. How the services will talk to each
other has not been implemented and is out of scope for this document; see the project-wide
[system overview](../../../architecture/system-overview.md) and
[service catalog](../../../architecture/service-catalog.md).

## Actors

| Actor | How it interacts today |
|---|---|
| API client (developer with curl/Postman, a frontend, or a future service) | Calls the REST endpoints over HTTP with JSON. |
| Developer / operator | Starts PostgreSQL with Docker Compose, runs the app, reads logs. |
| PostgreSQL | Stores the `users` table and Liquibase's tracking tables. |

> **No user roles exist.** There is no distinction between customers, sellers and
> administrators in the current code, and no authentication: every caller has full access.

## Architecture

```mermaid
flowchart LR
    client["API client"]

    subgraph app["ms-user (Spring Boot, port 8080)"]
        direction TB
        controller["UserController<br/>HTTP, validation (@Valid)"]
        handler["GlobalExceptionHandler<br/>errors → Problem Details"]
        service["UserServiceImpl<br/>business rules, transactions"]
        mapper["UserMapper<br/>DTO ⇄ entity"]
        encoder["PasswordEncoder<br/>BCrypt"]
        repo["UserRepository<br/>Spring Data JPA"]
        liquibase["Liquibase<br/>runs at startup"]

        controller --> service
        controller -. "exceptions" .-> handler
        service --> mapper
        service --> encoder
        service --> repo
    end

    db[("PostgreSQL 19<br/>database: ms_user")]

    client -->|"HTTP + JSON"| controller
    repo -->|"JDBC (HikariCP)"| db
    liquibase -->|"creates / updates schema"| db
```

## Internal request processing flow

Example: `POST /api/v1/users` (create a user).

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant UC as UserController
    participant S as UserServiceImpl
    participant R as UserRepository
    participant DB as PostgreSQL

    C->>UC: POST /api/v1/users (JSON)
    Note over UC: JSON → CreateUserRequest<br/>(trim, lower-case username/email)<br/>then @Valid checks
    alt validation fails
        UC-->>C: 400 Bad Request (field errors)
    end
    UC->>S: create(request)
    Note over S: transaction starts
    S->>R: existsByUsername(username)
    R->>DB: SELECT
    alt username taken
        S--xUC: throws DuplicateUsernameException
        UC-->>C: 409 Conflict (via GlobalExceptionHandler)
    end
    S->>R: existsByEmail(email)
    R->>DB: SELECT
    alt email taken
        S--xUC: throws DuplicateEmailException
        UC-->>C: 409 Conflict (via GlobalExceptionHandler)
    end
    Note over S: map DTO → User,<br/>password = BCrypt hash
    S->>R: save(user)
    Note over S: response DTO built,<br/>transaction commits (INSERT)
    S-->>UC: UserResponse
    UC-->>C: 201 Created + Location header
```

The other endpoints follow the same path (controller → service → repository) with the
rules described in the [User API](../api/user-api.md). Error responses are produced in one
place, the `GlobalExceptionHandler` (see [Exception handling](../technical/exception-handling.md)).

### Why this layering

- **The controller knows HTTP, nothing else.** It turns requests into DTOs, triggers
  validation and chooses status codes. Business rules can be tested without HTTP.
- **The service owns business rules and transactions.** Uniqueness checks, password hashing
  and "user must exist" checks live here, inside one database transaction per operation.
- **The repository only accesses data.** Spring Data JPA generates the queries from method
  names.
- **The entity never leaves the service.** Clients only see DTOs, so the database model can
  change without breaking the API, and the password hash can never leak into a response.

## External dependencies

| Dependency | Used for | Required at | Notes |
|---|---|---|---|
| PostgreSQL 19 | All persistent data | Runtime (startup fails without it) | Runs locally in Docker (`compose.yaml`). |
| Docker | PostgreSQL locally; throwaway PostgreSQL in tests | Development and tests | Integration tests start their own container. |
| Maven Central | Downloading dependencies | Build time | Via Gradle. |
| Elasticsearch, Logstash, Kibana | Collecting and searching logs | Optional, development | Local only (`compose.elk.yaml`); Logstash reads the log file, the application never connects to the stack, so it runs the same without it. See [Configuration](../technical/configuration.md#logging-and-the-elk-stack). |

No other external systems (message brokers, caches, other services, identity providers)
are used.

## Related documents

- [Project structure](project-structure.md)
- [Database design](database-design.md)
- [User API](../api/user-api.md)
