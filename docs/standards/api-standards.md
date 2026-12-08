# API Standards

Rules for the REST APIs of all CommerceX services. Status labels are explained in
[Engineering standards](engineering-standards.md#status-labels). Example: the
[`ms-user` API](../services/ms-user/api/user-api.md).

## 1. URLs and endpoint naming

| Rule | Status |
|---|---|
| All endpoints start with `/api/v<major>/`. | **Standard** (ADR-012) |
| Resources are **plural nouns**: `/api/v1/users`, not `/api/v1/user` or `/api/v1/getUsers`. | **Proposed** (as in `ms-user`) |
| A single resource is addressed by its id: `/api/v1/users/{id}`. | **Proposed** |
| Path variables are UUIDs (see [database standards](database-standards.md#2-ids)). | **Standard** (ADR-005) |
| Multi-word path segments use kebab-case (e.g. `/order-items`). | **Not yet standardized** (no example exists) |
| Nested resources (e.g. `/orders/{id}/items`) | **Not yet standardized** |
| Verbs in URLs for non-CRUD actions (e.g. `/users/{id}/block`) | **Not yet standardized** — `ms-user` blocks users through `PUT` with `status` instead. |

## 2. HTTP methods and status codes

| Operation | Method | Path | Success | Body | Status |
|---|---|---|---|---|---|
| Create | `POST` | `/resources` | `201 Created` + `Location` header | created resource | **Standard** (*Phase 1 brief*: REST conventions) |
| List | `GET` | `/resources` | `200 OK` | one page (see [pagination](#6-pagination-and-sorting)) | **Standard** |
| Read | `GET` | `/resources/{id}` | `200 OK` | resource | **Standard** |
| Full update | `PUT` | `/resources/{id}` | `200 OK` | updated resource | **Standard** |
| Delete | `DELETE` | `/resources/{id}` | `204 No Content` | none | **Standard** |
| Partial update | `PATCH` | | | | **Not yet standardized** (not used) |

| Rule | Status |
|---|---|
| `PUT` replaces all editable fields; required fields must be sent even if unchanged. Optional fields that are omitted or `null` are cleared. | **Proposed** (as in `ms-user`) |
| `DELETE` of a missing resource returns `404` (not `204`). | **Proposed** (as in `ms-user`) |
| Error status codes follow [error handling standards](error-handling-standards.md#4-http-status-mapping). | **Standard** |

## 3. Request DTOs

| Rule | Status |
|---|---|
| Separate request DTOs per operation: `Create<Entity>Request`, `Update<Entity>Request`. | **Standard** (*Phase 1 brief*) |
| Request DTOs contain only fields the client may set. Server-managed fields (`id`, `createdAt`, `updatedAt`, defaults like initial `status`) are not part of create requests. | **Standard** |
| Sensitive operations get their own endpoint rather than a field in a general update (e.g. `ms-user` does not allow password changes through `PUT`). | **Proposed** |
| Records with Bean Validation annotations; normalization in the compact constructor. | **Proposed** (ADR-015) |
| JSON field names are camelCase and equal the Java field names. | **Proposed** |
| Handling of unknown JSON fields | **Not yet standardized.** Spring Boot's default is used: unknown fields are **ignored**. Failing on them would catch client mistakes (e.g. a `password` sent in a `PUT`) but makes adding fields harder. |
| Lenient type coercion | **Not yet standardized.** With the defaults, `"firstName": 123` is accepted as `"123"` and an enum accepts its position (`"status": 1`). |

## 4. Validation

| Rule | Status |
|---|---|
| Every request body is validated with `@Valid` before the service is called. | **Standard** (*Phase 1 brief*) |
| Field limits match the database column sizes (e.g. `@Size(max = 50)` for `VARCHAR(50)`). | **Proposed** (as in `ms-user`) |
| All invalid fields are reported in one response (`400`, `errors` object). | **Proposed** (ADR-013) |
| Business rules that need the database (uniqueness, existence) are checked in the service, not with validation annotations. | **Proposed** |
| Path variables are typed (`UUID id`), so invalid values are rejected with `400` automatically. | **Proposed** |

## 5. Response DTOs and consistency

| Rule | Status |
|---|---|
| One response DTO per resource (`<Entity>Response`), used by all endpoints that return that resource. | **Standard** (*Phase 1 brief*) |
| Responses never contain entities, passwords, password hashes or other secrets. | **Standard** (*Phase 1 brief*) |
| Successful responses return the resource (or an array of resources) **directly**, without a wrapper. | **Proposed** (as in `ms-user`) — see [open question: response envelope](../architecture/architecture-decisions.md#open-questions) |
| Error responses use RFC 9457 Problem Details. | **Proposed** (ADR-013) |
| Absent optional values are returned as `null` (the field is present). | **Proposed** (as in `ms-user`) |
| Date-times are ISO-8601 strings in **UTC without offset** (`"2026-12-05T16:01:40.488404"`). | **Standard** (ADR-006) |
| Ids are UUID strings. | **Standard** (ADR-005) |
| Enums are returned by name (`"ACTIVE"`). | **Proposed** |
| Content type `application/json` (errors: `application/problem+json`). | **Proposed** |

## 6. Pagination and sorting

**Standard** (ADR-022: the owner approved this convention, 2026-12-08) — every collection
endpoint is paged. Implemented in `ms-user` (`GET /api/v1/users`).

| Aspect | Rule | Status |
|---|---|---|
| Query parameters | Spring Data defaults: `page` (0-based), `size`, `sort=<field>,<asc\|desc>` (repeatable) | **Standard** |
| Defaults | `page=0`, `size=20`, a stable default sort (e.g. `createdAt,desc`) | **Standard** |
| Maximum page size | `100` | **Standard** |
| Implementation | `Pageable` controller parameter (`@PageableDefault`), `Page<T>` from the repository | **Standard** |
| Response | Spring Data's stable page format (`PagedModel`): `{"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}` | **Standard** |
| Sortable fields | Explicitly allowed per endpoint; unknown sort fields → `400` | **Standard** |
| How the maximum is enforced | `spring.data.web.pageable.max-page-size: 100`: larger values are **reduced** to 100, not rejected (invalid `page`/`size` values fall back to the defaults) | **Proposed** (as in `ms-user`) |
| Where sort fields are checked | A list of allowed fields in the service implementation; anything else throws a `BadRequestException` subclass | **Proposed** (as in `ms-user`) |
| Stable order | The service appends `id` as the last sort key, so equal values never make rows skip or repeat between pages | **Proposed** (as in `ms-user`) |
| Indexes for sort fields | Whether every default sort column gets an index | **Not yet standardized** (see ADR-022) |

Example:

```http
GET /api/v1/users?page=0&size=20&sort=createdAt,desc
```

```json
{
  "content": [ { "id": "…", "username": "aysel.m", "...": "..." } ],
  "page": { "size": 20, "number": 0, "totalElements": 2, "totalPages": 1 }
}
```

Filtering parameters: **Not yet standardized.**

## 7. Versioning

| Rule | Status |
|---|---|
| Version in the path: `/api/v1/...`. | **Standard** (ADR-012) |
| Adding fields to responses or new optional request fields is non-breaking and stays in the same version. | **Proposed** |
| Removing/renaming fields, changing types or semantics is breaking and requires a new version. | **Proposed** |
| Deprecation period for old versions | **Not yet standardized** |

## 8. Headers

| Header | Rule | Status |
|---|---|---|
| `Content-Type: application/json` | Required for request bodies; other types → `415`. | **Proposed** |
| `Location` | Set on `201 Created`, pointing to the new resource. | **Standard** |
| `Accept-Language` | Affects standard Bean Validation messages only (Spring default). | **Not yet standardized** whether APIs are localized |
| Authentication headers | — | **Not yet standardized** (no authentication) |
| `X-Request-Id` | Optional on requests: a value of 1–64 letters, digits, `-` or `_` is used as the request id; anything else (or no header) gets a new UUID. Always set on responses, including errors; not part of the JSON body. | **Standard** (ADR-020) |

## 9. API documentation

| Rule | Status |
|---|---|
| Every endpoint is documented in `docs/services/ms-<domain>/api/` with method, URL, headers, parameters, request/response examples, validation rules and error cases. | **Proposed** (as for `ms-user`) |
| Examples are taken from real responses of the running service. | **Proposed** |
| Generated OpenAPI/Swagger | **Not yet standardized** (not used) |
