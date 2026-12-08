# Service Catalog

The list of all CommerceX services, with their status. **Only services marked
"Implemented" exist as code.**

## Overview

| Service | Status | Responsibility | Database | Local HTTP port | Documentation |
|---|---|---|---|---|---|
| `ms-user` | **Implemented** (Phase 1) | Users: profile data, account status, password hash | `ms_user` (PostgreSQL 19) | 8080 (`SERVER_PORT`) | [docs/services/ms-user](../services/ms-user/README.md) |
| `ms-auth` | Planned | Authentication (indicative, from the name) | not assigned | not assigned | — |
| `ms-product` | Planned | Product catalog (indicative) | not assigned | not assigned | — |
| `ms-inventory` | Planned | Stock levels (indicative) | not assigned | not assigned | — |
| `ms-cart` | Planned | Shopping carts (indicative) | not assigned | not assigned | — |
| `ms-order` | Planned | Orders (indicative) | not assigned | not assigned | — |
| `ms-payment` | Planned | Payments (indicative) | not assigned | not assigned | — |
| `ms-notification` | Planned | Notifications to users (indicative) | not assigned | not assigned | — |

"Indicative" responsibilities are derived from the service names only. No planned service
has been designed: its scope, API, data model and integrations must be decided (and
documented here) when work on it starts.

## ms-user

| | |
|---|---|
| Status | Implemented — Phase 1 complete |
| Purpose | Single owner of user data in CommerceX |
| API | `/api/v1/users` — create, list (paged), get, update (incl. block/unblock), delete. See [User API](../services/ms-user/api/user-api.md) |
| Data | Table `users` in database `ms_user` |
| Depends on | PostgreSQL only |
| Used by | No other service yet |
| Code location | Repository root (`src/`, `build.gradle`, `compose.yaml`) |
| Local infrastructure | Container `ms-user-postgres`, volume `ms-user-postgres-data` |
| Known limitations | No authentication, no filtering of the user list, hard delete, no optimistic locking. Full list: [ms-user limitations](../services/ms-user/README.md#current-limitations) |

### Overlap to resolve before `ms-auth`

`ms-user` currently stores the **password hash**. Login, password verification and password
change do not exist anywhere. When `ms-auth` is designed, it must be decided which service
owns credentials and how they are verified. This is an
[open question](architecture-decisions.md#open-questions), not a decision.

## Adding a service to this catalog

When a new service is started:

1. Agree its name (`ms-<domain>`), responsibility and boundaries with the project owner.
2. Decide the open questions it depends on (at least: repository layout, package root —
   [ADR-018](architecture-decisions.md#adr-018-java-package-root-for-services), local ports).
3. Add a row above and a section like the `ms-user` section.
4. Create `docs/services/ms-<domain>/` following the structure of
   [`ms-user`'s documentation](../services/ms-user/README.md).
