# Error Handling Standards

How all CommerceX services handle and report errors. Status labels are explained in
[Engineering standards](engineering-standards.md#status-labels). Reference:
[`ms-user` exception handling](../services/ms-user/technical/exception-handling.md).

## 1. Principles

| Rule | Status |
|---|---|
| Errors are turned into HTTP responses in **one place** per service: a `@RestControllerAdvice` named `GlobalExceptionHandler` in `common.exception`. | **Standard** (*Phase 1 brief*) |
| Controllers and services do not build error responses and do not catch exceptions to set status codes. | **Proposed** |
| Clients never see internal details: no stack traces, exception messages of unexpected errors, SQL, class names or database messages. | **Standard** (*Phase 1 brief*) |
| Error responses and logs do not contain passwords, hashes or echoed personal data. | **Standard** (*ms-user review*) |

## 2. Custom exceptions

| Rule | Status |
|---|---|
| Business errors are **unchecked** exceptions (extend `RuntimeException`), so they need no `throws` clauses and roll back transactions. | **Proposed** |
| Each service has abstract base exceptions in `common.exception`, one per HTTP category: `NotFoundException` (→ `404`), `ConflictException` (→ `409`), `BadRequestException` (→ `400`, for a well-formed request the API does not support, e.g. an unsortable field; added with ADR-022). | **Proposed** (as in `ms-user`) |
| Domain-specific exceptions live in `<domain>.exception` and extend a base class: `UserNotFoundException extends NotFoundException`. | **Proposed** |
| The global handler only knows the base classes, so new domain exceptions need no handler change. | **Proposed** |
| Messages are short, English, written for the API client, and safe to show. | **Standard** (*Phase 1 brief*: meaningful errors) |
| Messages do not repeat client-supplied personal data (`"Email is already registered"`, not `"Email x@y.com is already registered"`). Server-generated ids may be included (`"User not found with id: …"`). | **Standard** (*ms-user review*) |
| A new error category (e.g. `422` for business rule violations) gets a new abstract base class and one handler method. | **Proposed** |

## 3. Standard error response

**Proposed** (ADR-013): RFC 9457 Problem Details, built with Spring's `ProblemDetail`,
`Content-Type: application/problem+json`.

```json
{
  "status": 409,
  "title": "Conflict",
  "detail": "Email is already registered",
  "instance": "/api/v1/users"
}
```

Validation errors add an `errors` object (field → message):

```json
{
  "status": 400,
  "title": "Bad Request",
  "detail": "Validation failed",
  "instance": "/api/v1/users",
  "errors": {
    "email": "must be a well-formed email address",
    "password": "must be at least 8 characters long"
  }
}
```

| Field | Rule | Status |
|---|---|---|
| `status`, `title` | Always present (Spring fills `title` from the status). | **Proposed** |
| `detail` | Always present; safe, human-readable. | **Proposed** |
| `instance` | Request path; always present. | **Proposed** — **ms-user deviation:** missing on `405`, `406`, `415` and unknown-path `404` |
| `errors` | Only for field-level validation errors; one message per field. | **Proposed** |
| `type` | Not set (`about:blank`). | **Proposed** |
| Machine-readable error code | — | **Not yet standardized** |
| `timestamp` | — | **Not yet standardized** |
| Request id | Not in the body; returned in the `X-Request-Id` header. | **Standard** (ADR-020) |

`ms-user`'s handler extends `ResponseEntityExceptionHandler` so that Spring MVC's built-in
errors (unsupported method, wrong content type, type mismatch) produce the same format.
New services should copy this approach (**Proposed**).

## 4. HTTP status mapping

| Situation | Exception (example) | Status | `detail` | Status of rule |
|---|---|---|---|---|
| Request body fails Bean Validation | `MethodArgumentNotValidException` | `400` | `Validation failed` + `errors` | **Proposed** |
| Unknown enum value in body | `HttpMessageNotReadableException` (cause `InvalidFormatException`) | `400` | `Validation failed` + `errors` naming allowed values | **Proposed** |
| Malformed / unreadable body | `HttpMessageNotReadableException` | `400` | `Malformed request body` | **Proposed** |
| Invalid path variable (e.g. not a UUID) | `MethodArgumentTypeMismatchException` | `400` | Spring default | **Proposed** |
| Unsupported request option (e.g. `sort` by a field that is not sortable) | `BadRequestException` subclass | `400` | specific message naming what is allowed | **Proposed** |
| Resource does not exist | `NotFoundException` subclass | `404` | specific message | **Proposed** |
| Unique value already used | `ConflictException` subclass | `409` | specific message | **Proposed** |
| Database constraint violated (race condition) | `DataIntegrityViolationException` | `409` | `The request conflicts with existing data` | **Proposed** |
| Method not supported / not acceptable / wrong content type | Spring MVC exceptions | `405` / `406` / `415` | Spring default | **Proposed** |
| Anything else | `Exception` | `500` | `An unexpected error occurred` | **Standard** (*Phase 1 brief*) |
| Authentication / authorization failures (`401`/`403`) | — | — | — | **Not yet standardized** |
| Business rule violations that are neither 404 nor 409 (e.g. `422`) | — | — | — | **Not yet standardized** |

## 5. Logging

| Rule | Status |
|---|---|
| Use SLF4J through Lombok `@Slf4j`; never `System.out`. | **Proposed** |
| Unexpected errors (`500`): log at `ERROR` **with** the stack trace. | **Proposed** (as in `ms-user`) |
| Database constraint violations: log at `WARN` with the **constraint name only** (the database message contains the conflicting value). | **Standard** (*ms-user review*) |
| Expected client errors (`400`, `404`, `409` from business exceptions): no exception log; they appear only in the request log line with their status. | **Proposed** (as in `ms-user`) |
| Never log passwords, hashes, tokens, full request bodies containing personal data, or connection strings with credentials. | **Standard** |
| Log format: plain text on the console; when `LOG_FILE` is set, also a file in ECS JSON (Spring Boot structured logging, `logging.structured.format.file: ecs`). No extra logging library. | **Standard** (ADR-019, *ELK request*) |
| Log collection: Logstash reads the log file and writes to the Elasticsearch data stream `logs-<service>-default` (service name with `_` instead of `-`); local stack in a separate `compose.elk.yaml`. | **Standard** (ADR-019, *ELK request*) |
| Tests do not write the log file. | **Standard** (ADR-019) |
| Every request gets a request id (`X-Request-Id` header or a new UUID), kept in the MDC as `http.request.id` while the request is handled, so every log line of the request carries it. | **Standard** (ADR-020) |
| One `INFO` line per request after the response, from a servlet filter: method, path (no query string), status, duration; as message and as ECS fields. No headers, body or client IP. | **Standard** (ADR-020) |
| Client-supplied values in log lines (method, path) have control characters replaced (`_`), so a client cannot forge log lines (log injection). | **Proposed** (as in `ms-user`) |
| Business changes (create, update, delete) are logged at `INFO` in the service with the entity id only, after the transaction committed. | **Standard** (ADR-020) |
| Log levels per environment | **Not yet standardized** |

## 6. Checklist for a new error case

1. Can it be expressed by an existing base class (`NotFoundException`, `ConflictException`,
   `BadRequestException`)?
   Then add a subclass in `<domain>.exception` — done.
2. Otherwise propose a new category (base class + handler method + status) and record it
   here.
3. Write the message for the client; no personal data, no internals.
4. Add a web-layer test asserting status and `detail`
   (see [testing standards](testing-standards.md)).
5. Document the error in the service's API documentation.
