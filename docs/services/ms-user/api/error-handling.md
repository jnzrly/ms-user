# Error Handling (API)

This page describes the errors a **client** of the API can receive. How they are produced
inside the service is explained in
[Exception handling (internals)](../technical/exception-handling.md).

## Error response format

Every error is returned as a **Problem Details** object as defined in
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457), with
`Content-Type: application/problem+json`.

```json
{
  "detail": "User not found with id: 3f2b8c1e-0000-4000-8000-000000000000",
  "instance": "/api/v1/users/3f2b8c1e-0000-4000-8000-000000000000",
  "status": 404,
  "title": "Not Found"
}
```

| Field | Always present? | Description |
|---|---|---|
| `status` | yes | The HTTP status code, repeated in the body. |
| `title` | yes | Standard reason phrase for the status (`Bad Request`, `Not Found`, ...). |
| `detail` | yes | Human-readable explanation of this specific error. |
| `instance` | almost always | The request path that caused the error. Missing on `405`, `406`, `415` and unknown-path `404` responses (see [Known inconsistencies](#known-inconsistencies)). |
| `errors` | only for field validation errors | Object mapping **field name → message**. |
| `type` | never sent | Defaults to `about:blank` per RFC 9457, which means "the status code says it all". |

**Why a standard format?** Clients can handle every error with one piece of code: check
`status`, show `detail`, and if `errors` is present, show the message next to each form
field. Spring supports this format out of the box, so Spring's own errors (wrong method,
wrong content type) use the same shape as the service's errors.

## HTTP status codes

| Status | Meaning in ms-user | Typical cause |
|---|---|---|
| `200 OK` | Success with body | `GET`, `PUT` |
| `201 Created` | User created | `POST` |
| `204 No Content` | User deleted | `DELETE` |
| `400 Bad Request` | The request itself is invalid | Validation failure, malformed JSON, invalid UUID, unknown enum value, unsupported `sort` field |
| `404 Not Found` | User or path does not exist | Unknown user id, unknown URL |
| `405 Method Not Allowed` | HTTP method not supported on this path | `PATCH` |
| `406 Not Acceptable` | Requested response format not available | `Accept: application/xml` |
| `409 Conflict` | Request conflicts with existing data | Duplicate username or email |
| `415 Unsupported Media Type` | Request body is not JSON | `Content-Type: text/plain` |
| `500 Internal Server Error` | Unexpected failure | Database down, bug |

## Error cases in detail

### Invalid input (validation errors) → `400`

Triggered when the JSON is well-formed but one or more fields break the
[validation rules](user-api.md#validation-rules). All invalid fields are reported in one
response, **one message per field**.

```json
{
  "detail": "Validation failed",
  "instance": "/api/v1/users",
  "status": 400,
  "title": "Bad Request",
  "errors": {
    "firstName": "must not be blank",
    "email": "must be a well-formed email address",
    "phoneNumber": "must be 7-15 digits, optionally starting with '+'",
    "password": "must be at least 8 characters long",
    "username": "size must be between 3 and 50"
  }
}
```

Things to know:

- The **order of the fields** in `errors` is not fixed. Look fields up by name.
- If a field breaks several rules (e.g. `username` is both too short and has invalid
  characters), only **one** of the messages is returned; which one is not defined.
- Field messages follow the request's `Accept-Language` header. With `Accept-Language: de`,
  `"must not be blank"` becomes `"darf nicht leer sein"`. Custom messages (username pattern,
  phone pattern, password length) and `detail` are always English.

### Invalid enum value → `400`

An unknown `status` value is reported like a validation error, naming the allowed values:

```json
{
  "detail": "Validation failed",
  "instance": "/api/v1/users/061fee3e-9f65-410f-acd2-9cfdbe6fb028",
  "status": 400,
  "title": "Bad Request",
  "errors": {
    "status": "must be one of [ACTIVE, BLOCKED]"
  }
}
```

### Malformed or missing body → `400`

Invalid JSON syntax, an empty body, or a value of an impossible type (for example an object
or array where text is expected):

```json
{
  "detail": "Malformed request body",
  "instance": "/api/v1/users",
  "status": 400,
  "title": "Bad Request"
}
```

The parser's own error message is deliberately hidden because it contains internal class
names.

### Invalid id in the path → `400`

```json
{
  "detail": "Failed to convert 'id' with value: 'not-a-uuid'",
  "instance": "/api/v1/users/not-a-uuid",
  "status": 400,
  "title": "Bad Request"
}
```

### Unsupported sort field → `400`

Returned by `GET /api/v1/users` when a `sort` parameter names a field that cannot be sorted
by (see [List users](user-api.md#2-list-users-paged)). The rejected value is not repeated;
the message lists the allowed fields.

```json
{
  "detail": "Sorting is supported only by: createdAt, updatedAt, username, email",
  "instance": "/api/v1/users",
  "status": 400,
  "title": "Bad Request"
}
```

### Missing user → `404`

Returned by `GET`, `PUT` and `DELETE` on `/api/v1/users/{id}` when no user has that id
(including users that were already deleted):

```json
{
  "detail": "User not found with id: 3f2b8c1e-0000-4000-8000-000000000000",
  "instance": "/api/v1/users/3f2b8c1e-0000-4000-8000-000000000000",
  "status": 404,
  "title": "Not Found"
}
```

### Duplicate username → `409`

The username is compared **case-insensitively** (usernames are stored lower-case), so
`RASHAD_A` conflicts with an existing `rashad_a`. On `PUT`, a user's own current username
does not count as a conflict.

```json
{
  "detail": "Username is already taken",
  "instance": "/api/v1/users",
  "status": 409,
  "title": "Conflict"
}
```

### Duplicate email → `409`

Same rules as for usernames: case-insensitive, and the user's own email is allowed on `PUT`.

```json
{
  "detail": "Email is already registered",
  "instance": "/api/v1/users",
  "status": 409,
  "title": "Conflict"
}
```

The conflicting value is **intentionally not repeated** in the message. The client already
knows what it sent, and keeping personal data out of error messages keeps it out of logs of
proxies and API gateways.

If both the username and the email are taken, only the username error is returned.

### Database constraint violation → `409`

The service checks uniqueness before saving, but two identical requests arriving at the
same time can both pass that check. The database's unique constraint then rejects one of
them, and the client receives a generic conflict:

```json
{
  "detail": "The request conflicts with existing data",
  "instance": "/api/v1/users",
  "status": 409,
  "title": "Conflict"
}
```

The database's own message (which names tables, columns and the conflicting value) is never
sent to the client.

### Unexpected error → `500`

Anything not covered above — for example the database being unreachable — returns:

```json
{
  "detail": "An unexpected error occurred",
  "instance": "/api/v1/users",
  "status": 500,
  "title": "Internal Server Error"
}
```

No stack trace or exception message is ever included. The full details are written to the
service log at `ERROR` level. When the database is down, this response arrives after about
**10 seconds** (the configured connection timeout).

### Requests the service cannot route

```http
HTTP/1.1 405
Allow: PUT, GET, DELETE
Content-Type: application/problem+json

{"detail":"Method 'PATCH' is not supported.","status":405,"title":"Method Not Allowed"}
```

```json
{"detail":"Content-Type 'text/plain;charset=UTF-8' is not supported.","status":415,"title":"Unsupported Media Type"}
```

```json
{"detail":"Acceptable representations: [application/json, application/*+json].","status":406,"title":"Not Acceptable"}
```

```json
{"detail":"No static resource api/v1/products.","status":404,"title":"Not Found"}
```

## Known inconsistencies

These are current behaviours, documented as they are:

| Behaviour | Details |
|---|---|
| `instance` missing on some errors | `405`, `406`, `415` and unknown-path `404` responses have no `instance` field. All other errors include it. |
| Unknown-path `404` wording | Says `No static resource ...` because Spring treats unknown paths as missing static files. |
| Numeric enum values accepted | `"status": 0` and `"status": 1` are accepted as **positions** in the enum (`ACTIVE`, `BLOCKED`). Other numbers are rejected with the normal enum error. Always send the name. |
| Numbers accepted for text fields | `"firstName": 123` is accepted and stored as `"123"`. Only objects and arrays are rejected for text fields. |
| Mixed languages | Standard field messages follow `Accept-Language`; `detail` and custom messages are always English. |
| No machine-readable error codes | Clients must distinguish e.g. duplicate username from duplicate email by the `detail` text. There is no stable `code` field. |
