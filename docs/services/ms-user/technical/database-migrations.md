# Database Migrations (Liquibase)

## Why Liquibase

The database schema is code: it must be versioned, reviewed and applied the same way in
every environment. Liquibase does this with **changelog files** in the repository. Each
change is a **changeset** that runs exactly once per database, and Liquibase records which
changesets have run.

Hibernate's `ddl-auto: update` is deliberately **not** used: it cannot rename or drop
columns, cannot migrate data, leaves no history and can make different changes in different
environments. Here Hibernate runs with `ddl-auto: validate` and only checks that the
entities match the schema Liquibase built.

## Configuration

| Item | Value |
|---|---|
| Dependency | `spring-boot-starter-liquibase` (Liquibase 5.0) |
| Property | `spring.liquibase.change-log: classpath:db/changelog/db.changelog-master.yaml` |
| When it runs | Automatically at **application startup**, before Hibernate validates the schema and before the web server accepts requests |
| Database / user | The application's datasource (`DB_*` variables) |
| Format | YAML |

## Changelog structure

```text
src/main/resources/db/changelog/
├── db.changelog-master.yaml          entry point; only includes other files, in order
└── changes/
    └── 001-create-users-table.yaml   one file per change, numbered
```

`db.changelog-master.yaml`:

```yaml
databaseChangeLog:
  - include:
      file: db/changelog/changes/001-create-users-table.yaml
```

Conventions used in this project:

| Convention | Example | Reason |
|---|---|---|
| One changeset per file | `001-create-users-table.yaml` | Small, reviewable changes; clear history. |
| Three-digit prefix, descriptive name | `002-add-...` | Files sort in execution order. |
| Changeset `id` = file name without extension | `id: 001-create-users-table` | Easy to find a changeset from the `databasechangelog` table. |
| `author: ms-user` | | Team/service name instead of a person. |
| Explicitly named constraints | `pk_users`, `uk_users_email`, `ck_users_status` | Readable error messages and easy to reference in later changesets. |

## Migration history

| Order | Changeset id | Author | File | What it does |
|---|---|---|---|---|
| 1 | `001-create-users-table` | `ms-user` | `changes/001-create-users-table.yaml` | Creates table `users` with primary key `pk_users`, unique constraints `uk_users_username` and `uk_users_email`, and the check constraint `ck_users_status`. Rollback: drops the table. |

The resulting table is described in [Database design](../architecture/database-design.md).

### Changeset 001 (abridged)

```yaml
databaseChangeLog:
  - changeSet:
      id: 001-create-users-table
      author: ms-user
      changes:
        - createTable:
            tableName: users
            columns:
              - column:
                  name: id
                  type: UUID
                  constraints:
                    primaryKey: true
                    primaryKeyName: pk_users
              - column:
                  name: username
                  type: VARCHAR(50)
                  constraints:
                    nullable: false
                    unique: true
                    uniqueConstraintName: uk_users_username
              # ... first_name, last_name, email, password, phone_number,
              #     status, created_at, updated_at
        - sql:
            sql: ALTER TABLE users ADD CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'BLOCKED'))
      rollback:
        - dropTable:
            tableName: users
```

## How migrations are executed

```mermaid
sequenceDiagram
    participant App as ms-user (startup)
    participant LB as Liquibase
    participant DB as PostgreSQL

    App->>LB: start
    LB->>DB: create tracking tables if missing
    LB->>DB: acquire lock (databasechangeloglock)
    LB->>DB: read databasechangelog
    loop each changeset in master order
        alt not yet executed
            LB->>DB: run changeset
            LB->>DB: insert row into databasechangelog (with checksum)
        else already executed
            LB->>LB: compare checksum, skip
        end
    end
    LB->>DB: release lock
    App->>App: Hibernate validates schema (ddl-auto: validate)
    App->>App: start web server on port 8080
```

If a changeset fails, startup stops with an error. PostgreSQL runs DDL inside transactions,
so a failed changeset is rolled back and recorded as not executed.

### Checksums

For each executed changeset Liquibase stores an MD5 checksum (`databasechangelog.md5sum`).
If someone edits an already-executed changeset, the checksums no longer match and the
application **refuses to start** with a validation error. This protects environments from
drifting apart.

> **Golden rule:** never edit a changeset that has been applied to any shared database.
> Fix mistakes with a **new** changeset.
>
> Changing only a `rollback` block does not change the checksum.

## Adding a new migration

Example: add an optional `date_of_birth` column. (This is an **illustration** of the
process, not a planned feature.)

**1. Create a new file** `src/main/resources/db/changelog/changes/002-add-users-date-of-birth.yaml`:

```yaml
databaseChangeLog:
  - changeSet:
      id: 002-add-users-date-of-birth
      author: ms-user
      changes:
        - addColumn:
            tableName: users
            columns:
              - column:
                  name: date_of_birth
                  type: DATE
```

`addColumn` can be rolled back automatically (Liquibase drops the column), so no
`rollback` block is needed here.

**2. Include it** at the end of `db.changelog-master.yaml`:

```yaml
databaseChangeLog:
  - include:
      file: db/changelog/changes/001-create-users-table.yaml
  - include:
      file: db/changelog/changes/002-add-users-date-of-birth.yaml
```

**3. Update the entity** so Hibernate's validation passes:

```java
@Setter
@Column(name = "date_of_birth")
private LocalDate dateOfBirth;
```

**4. Run the tests** (`./gradlew test`). The integration tests run all changelogs against a
fresh PostgreSQL and start the full application, so a broken migration or a mismatch
between entity and table fails the build.

**5. Start the application.** Liquibase applies `002` to your local database; the log shows
`Liquibase: Update has been successful`.

### Rules of thumb

| Do | Don't |
|---|---|
| Add a new changeset for every change | Edit an applied changeset |
| Name constraints and indexes explicitly | Rely on generated names |
| Add a `rollback` block when using `sql` or other changes Liquibase cannot undo | Assume every change can be rolled back |
| Make a `NOT NULL` column safe for existing rows (default value or data migration first) | Add a `NOT NULL` column without a default to a table with data |
| Update the JPA entity in the same commit | Leave entity and schema out of sync (startup fails) |

## Rollback strategy

| Changeset | Rollback | Source |
|---|---|---|
| `001-create-users-table` | Drop table `users` (removes all data) | Explicit `rollback` block, required because the check constraint is added with raw SQL, which Liquibase cannot undo by itself |

- Liquibase can automatically undo many change types (`createTable`, `addColumn`,
  `createIndex`, ...) but **not** `sql`, `dropTable`, `dropColumn` or data changes. Those
  need an explicit `rollback` block.
- The rollback of changeset 001 was verified once: it removes the table, and re-applying
  the changelog recreates it.
- **Rollback is not automated.** The application only runs *forward* migrations. Rolling
  back requires running Liquibase manually (for example via the Liquibase CLI with the
  same changelog and connection settings); this project does not include a Gradle task or
  script for it.
- In practice, the preferred way to undo a deployed change is a **new forward changeset**
  (roll-forward). Rollback blocks are mainly a safety net for development and failed
  releases.

## Resetting the local database

The quickest way to start over locally is to delete the Docker volume; Liquibase rebuilds
the schema on the next application start:

```bash
docker compose down -v     # deletes ALL local data
docker compose up -d
./gradlew bootRun
```
