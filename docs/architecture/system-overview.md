# CommerceX — System Overview

## What CommerceX is

CommerceX is an e-commerce platform that is built incrementally. The long-term vision from
the project brief:

- Customers browse products and place orders.
- Sellers manage their products and inventory.
- Administrators manage the platform.
- An AI assistant eventually provides product recommendations and customer support.

**Only a small part of this exists today.** This page separates what is implemented from
what is planned.

## Current state

| Aspect | State |
|---|---|
| Implemented services | **1** — [`ms-user`](../services/ms-user/README.md) (user management) |
| Planned services | 7 — see the [service catalog](service-catalog.md) |
| Communication between services | None (there is only one service) |
| Authentication / authorization | None — all endpoints are public |
| Infrastructure | PostgreSQL 19 in Docker Compose for local development; optional local log stack (Elasticsearch, Logstash, Kibana — [ADR-019](architecture-decisions.md#adr-019-local-log-stack-elk-with-ecs-json-log-files)); no deployment setup |
| Roadmap technologies (Spring AI, Spring Cloud, MongoDB, Cassandra, Kafka, RabbitMQ) | Not used ([ADR-011](architecture-decisions.md#adr-011-introduce-technologies-only-when-a-requirement-needs-them)) |

## Architecture

### Today

```mermaid
flowchart LR
    client["API client<br/>(curl, Postman)"] -->|"HTTP/JSON<br/>/api/v1/users"| user
    subgraph user_svc["ms-user (Spring Boot, Java 25)"]
        user["REST API → service → repository"]
    end
    user -->|JDBC| userdb[("PostgreSQL 19<br/>ms_user")]
```

### Target direction (planned, not designed)

```mermaid
flowchart TB
    client["Clients"]
    subgraph implemented["Implemented"]
        msuser["ms-user"] --- dbuser[("ms_user")]
    end
    subgraph planned["Planned — not implemented, interactions not designed"]
        auth["ms-auth"]
        product["ms-product"]
        inventory["ms-inventory"]
        cart["ms-cart"]
        order["ms-order"]
        payment["ms-payment"]
        notification["ms-notification"]
    end
    client --> msuser
    client -.-> planned
```

The planned services are names from the roadmap. Their responsibilities, APIs, data and
interactions have **not** been designed. In particular, it is not decided:

- whether clients call services directly or through a gateway,
- whether services talk synchronously (REST) or asynchronously (messaging),
- how authentication works across services.

These are listed as [open questions](architecture-decisions.md#open-questions).

## Architectural principles

These hold for every current and future service. Each links to the decision that
establishes it.

| Principle | Meaning | Decision |
|---|---|---|
| Service per business capability | Each service (`ms-<domain>`) owns one area of the business. | [ADR-001](architecture-decisions.md#adr-001-independent-services-each-owning-its-database) |
| Database per service | A service's data is accessible only through its API. No shared database, no cross-service SQL. | [ADR-001](architecture-decisions.md#adr-001-independent-services-each-owning-its-database) |
| Same stack everywhere | Java 25, Spring Boot, PostgreSQL 19, Liquibase, Gradle Groovy. | [ADR-002](architecture-decisions.md#adr-002-baseline-technology-stack) |
| Layered services | Controller → service → repository, DTOs at the boundary. | [ADR-003](architecture-decisions.md#adr-003-layered-package-structure-inside-each-service) |
| Schema as code | Liquibase migrations; Hibernate validates only. | [ADR-004](architecture-decisions.md#adr-004-liquibase-owns-the-schema-hibernate-only-validates) |
| No shared libraries (yet) | Infrastructure code is copied per service rather than shared. | [ADR-010](architecture-decisions.md#adr-010-no-shared-libraries-between-services-for-now) |
| Simplicity first | New technologies only for a concrete requirement. | [ADR-011](architecture-decisions.md#adr-011-introduce-technologies-only-when-a-requirement-needs-them) |
| Secrets outside the code | Configuration and credentials from environment variables. | [ADR-009](architecture-decisions.md#adr-009-configuration-and-secrets-through-environment-variables) |

## Evolution so far

| Step | What happened |
|---|---|
| Phase 1 | The project was initialized as a layered Spring Boot application with a user module (package `com.commercex`, modules `common` and `user`), PostgreSQL and Liquibase. |
| Rename | The application became the service `ms-user`; the database became `ms_user`. |
| Review | Bugs and security issues were fixed (password byte limit, UTC timestamps, case-insensitive usernames, database bound to localhost, no personal data in error messages and logs). |
| Upgrade | Java 21 → 25, PostgreSQL 17 → 19. |
| Standards | This documentation set: project-wide standards and ADRs. |

## Where to go next

| You want to... | Read |
|---|---|
| Know which services exist | [Service catalog](service-catalog.md) |
| Understand why things are the way they are | [Architecture decisions](architecture-decisions.md) |
| Build or change a service | [Engineering standards](../standards/engineering-standards.md) |
| Work on `ms-user` | [ms-user documentation](../services/ms-user/README.md) |
