# Exception Handling (Internals)

This page explains **how** errors are produced inside ms-user. For the responses a client
sees, read [Error handling (API)](../api/error-handling.md).

## Design goals

1. **One place** turns exceptions into HTTP responses: `GlobalExceptionHandler`. Controllers
   and services contain no `try/catch` for HTTP purposes.
2. **One format** for all errors: RFC 9457 Problem Details (Spring's `ProblemDetail` class).
3. **Nothing internal leaks**: no stack traces, SQL, class names or database messages in
   responses.
4. **Modules stay independent**: the handler knows only generic base exceptions, not
   user-specific ones.

## Exception hierarchy

```mermaid
classDiagram
    class RuntimeException
    class NotFoundException {
        <<abstract>>
        common.exception
    }
    class ConflictException {
        <<abstract>>
        common.exception
    }
    class BadRequestException {
        <<abstract>>
        common.exception
    }
    class UnsupportedSortException {
        user.exception
        +UnsupportedSortException(Collection~String~ sortableFields)
    }
    class UserNotFoundException {
        user.exception
        +UserNotFoundException(UUID id)
    }
    class DuplicateUsernameException {
        user.exception
        +DuplicateUsernameException()
    }
    class DuplicateEmailException {
        user.exception
        +DuplicateEmailException()
    }
    RuntimeException <|-- NotFoundException
    RuntimeException <|-- ConflictException
    NotFoundException <|-- UserNotFoundException
    ConflictException <|-- DuplicateUsernameException
    ConflictException <|-- DuplicateEmailException
    RuntimeException <|-- BadRequestException
    BadRequestException <|-- UnsupportedSortException
```

| Exception | Package | Thrown by | Message | HTTP |
|---|---|---|---|---|
| `UserNotFoundException` | `user.exception` | `UserServiceImpl.findUser` (used by get, update, delete) | `User not found with id: <id>` | `404` |
| `DuplicateUsernameException` | `user.exception` | `UserServiceImpl.create` / `update` | `Username is already taken` | `409` |
| `DuplicateEmailException` | `user.exception` | `UserServiceImpl.create` / `update` | `Email is already registered` | `409` |
| `UnsupportedSortException` | `user.exception` | `UserServiceImpl.getAll` (a sort field outside `SORTABLE_FIELDS`) | `Sorting is supported only by: createdAt, updatedAt, username, email` | `400` |

All are **unchecked** (`RuntimeException`), so they do not clutter method signatures, and
Spring's `@Transactional` rolls back the transaction when they are thrown.

The duplicate exceptions deliberately do not include the duplicate value in their message
(see [API error handling](../api/error-handling.md#duplicate-email--409)).

## `GlobalExceptionHandler`

`common.exception.GlobalExceptionHandler` is a `@RestControllerAdvice` that **extends
Spring's `ResponseEntityExceptionHandler`**. The base class already converts all standard
Spring MVC exceptions (unsupported method, wrong content type, type mismatch, ...) into
`ProblemDetail` responses; the subclass adds the project's own cases and customizes two
standard ones.

### Handler methods

| Handles | Method | Status | `detail` | Logging |
|---|---|---|---|---|
| `NotFoundException` (and subclasses) | `handleNotFound` | `404` | exception message | none |
| `BadRequestException` (and subclasses) | `handleBadRequest` | `400` | exception message | none |
| `ConflictException` (and subclasses) | `handleConflict` | `409` | exception message | none |
| `DataIntegrityViolationException` | `handleDataIntegrity` | `409` | `The request conflicts with existing data` | `WARN` with the **constraint name only** |
| `MethodArgumentNotValidException` (failed `@Valid`) | `handleMethodArgumentNotValid` (override) | `400` | `Validation failed` + `errors` map | none |
| `HttpMessageNotReadableException` (bad JSON) | `handleHttpMessageNotReadable` (override) | `400` | `Malformed request body`, or `Validation failed` + `errors` for an unknown enum value | none |
| Other standard Spring MVC exceptions | inherited from `ResponseEntityExceptionHandler` | `400`/`404`/`405`/`406`/`415`/... | Spring's default text | Spring's default |
| Any other `Exception` | `handleUnexpected` | `500` | `An unexpected error occurred` | `ERROR` with full stack trace |

Spring picks the **most specific** matching handler, so the catch-all `Exception` handler is
only used when nothing else matches.

### How a request becomes an error response

```mermaid
flowchart TB
    req["Incoming request"] --> parse{"JSON readable?"}
    parse -- no --> e1["HttpMessageNotReadableException"] --> r400a["400 Malformed request body<br/>or 400 Validation failed (enum)"]
    parse -- yes --> valid{"@Valid passes?"}
    valid -- no --> e2["MethodArgumentNotValidException"] --> r400b["400 Validation failed + errors"]
    valid -- yes --> svc["UserServiceImpl"]
    svc --> found{"user exists?"}
    found -- no --> e3["UserNotFoundException"] --> r404["404"]
    found -- yes --> uniq{"username/email free?"}
    uniq -- no --> e4["Duplicate...Exception"] --> r409a["409 specific message"]
    uniq -- yes --> db{"database accepts?"}
    db -- "constraint violated" --> e5["DataIntegrityViolationException"] --> r409b["409 generic message"]
    db -- "other failure" --> e6["any other exception"] --> r500["500 generic message"]
    db -- yes --> ok["2xx response"]
```

### Validation errors

`handleMethodArgumentNotValid` collects the field errors into a map:

```java
Map<String, String> errors = new LinkedHashMap<>();
ex.getBindingResult().getFieldErrors()
        .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
```

`putIfAbsent` keeps the **first** message per field, so a field breaking several rules
reports one of them. Bean Validation does not guarantee an order, which is why the order of
fields and the chosen message are not stable.

### Unknown enum values

When Jackson cannot convert a value such as `"status": "DELETED"`, it throws an
`InvalidFormatException` (Jackson 3, package `tools.jackson.databind.exc`), wrapped in
Spring's `HttpMessageNotReadableException`. The handler searches the cause chain; if the
target type is an enum, it builds a validation-style response naming the field (from the
JSON path) and the allowed values (`Enum.getEnumConstants()`). Any other parse problem gets
the generic `Malformed request body`, because Jackson's messages contain Java class names.

### Database constraint violations

```java
ConstraintViolationException violation = findCause(ex, ConstraintViolationException.class);
log.warn("Data integrity violation on constraint '{}'",
        violation != null ? violation.getConstraintName() : "unknown");
```

PostgreSQL's error text contains the conflicting value (for example an email address), i.e.
personal data. The handler therefore logs only the **constraint name** (e.g.
`uk_users_email`), which is enough to diagnose the problem, and returns a generic message.

`findCause` walks the exception's cause chain, because the original exception is wrapped
several times (Spring → Hibernate → JDBC driver).

### The `instance` field

- For the handler's own methods, `problem(...)` sets `instance` to the request URI.
- For inherited handlers, the overridden `handleExceptionInternal` adds it when the body is
  already a `ProblemDetail`.
- Some standard exceptions (`405`, `406`, `415`, unknown path) reach
  `handleExceptionInternal` **without** a body yet; Spring creates the body afterwards, so
  those responses currently have no `instance`.

## Transactions and exceptions

All business exceptions are thrown inside `@Transactional` service methods. Because they are
unchecked, Spring **rolls back** the transaction automatically, so a failed request never
leaves partial changes.

A special case is `create`: the `INSERT` is executed when the transaction **commits**, after
the service method has returned. A unique-constraint violation at that point still arrives
as a `DataIntegrityViolationException` and is handled as `409`.

## How to add a new error

**Case 1 — a new "not found" or "conflict" situation.** Extend the matching base class; no
change to the handler is needed.

```java
package com.commercex.user.exception;

import com.commercex.common.exception.ConflictException;

public class ExampleConflictException extends ConflictException {   // illustration only
    public ExampleConflictException() {
        super("Human-readable, safe message");
    }
}
```

**Case 2 — a new category** (e.g. a business rule violation that should be `422`). Add an
abstract base class in `common.exception` and one `@ExceptionHandler` method in
`GlobalExceptionHandler` that uses the existing `problem(status, detail, request)` helper.

**Rules for messages**

- Write them for the API client: short, clear, in English.
- Never include passwords, hashes, SQL, stack traces or class names.
- Avoid echoing personal data (emails, phone numbers) back.
