# Development Guide

Conventions and practical how-tos for changing ms-user. Read
[Project structure](../architecture/project-structure.md) first.

## Coding conventions used in this project

| Topic | Convention | Example in the code |
|---|---|---|
| Dependency injection | Constructor injection only, via Lombok `@RequiredArgsConstructor` and `final` fields. No `@Autowired` on fields. | `UserServiceImpl`, `UserController` |
| Layering | Controller → Service → Repository. Controllers never use repositories or entities. | `UserController` only uses `UserService` and DTOs |
| API contract | Request and response bodies are **records** in `dto.request` / `dto.response`. Entities are never returned. | `CreateUserRequest`, `UserResponse` |
| Mapping | Only in `UserMapper`, written by hand. No mapping code in controllers or services. | `userMapper.toResponse(user)` |
| Business rules | Only in the service implementation. | uniqueness checks, password hashing |
| Transactions | Class-level `@Transactional(readOnly = true)` on the service; `@Transactional` on writing methods. | `UserServiceImpl` |
| Errors | Throw a specific exception extending `NotFoundException` / `ConflictException`; never build error responses in controllers. | `UserNotFoundException` |
| Validation | Bean Validation annotations on the request records; `@Valid` in the controller. | `@NotBlank @Size(max = 50)` |
| Normalization | In the request record's compact constructor, before validation. | `username = lowerCase(username)` |
| Lombok | Only where it removes real boilerplate: `@Getter`, `@Setter` on specific fields, `@NoArgsConstructor`, `@RequiredArgsConstructor`, `@Slf4j`. Never `@Data` on entities. | `User` |
| Schema changes | Only with a new Liquibase changeset. | `001-create-users-table.yaml` |
| Comments | Explain **why**, not what. | comments in `application.yml`, `User` |

## Request lifecycle in code

Following `PUT /api/v1/users/{id}` through the code (excerpt; the trailing comments are
added for this guide):

```java
// 1. UserController — HTTP only
@PutMapping("/{id}")
public ResponseEntity<UserResponse> update(@PathVariable UUID id,
                                           @Valid @RequestBody UpdateUserRequest request) {
    return ResponseEntity.ok(userService.update(id, request));
}

// 2. UserServiceImpl — business rules inside one transaction
@Override
@Transactional
public UserResponse update(UUID id, UpdateUserRequest request) {
    User user = findUser(id);                                        // 404 if missing

    if (!request.username().equals(user.getUsername())               // only if changed
            && userRepository.existsByUsernameAndIdNot(request.username(), id)) {
        throw new DuplicateUsernameException();                       // 409
    }
    if (!request.email().equals(user.getEmail())
            && userRepository.existsByEmailAndIdNot(request.email(), id)) {
        throw new DuplicateEmailException();                          // 409
    }

    userMapper.updateEntity(request, user);
    userRepository.flush();
    return userMapper.toResponse(user);
}
```

Three details worth understanding:

- **Uniqueness is checked before the entity is modified.** If the entity were changed first,
  Hibernate would flush the change to the database before running the `exists...` query
  (automatic flush), and the unique constraint would fail before the friendly check runs.
- **Only changed values are checked.** An unchanged username or email cannot collide with
  another user (the unique constraint guarantees nobody else has it), so the query is
  skipped. Most updates change neither, and then cost no uniqueness query at all.
- **`flush()` and no `save()`.** The user was loaded in this transaction, so it is
  *managed*: Hibernate writes its changes without `save()` (which would only call `merge`
  on it). Flushing runs the `UPDATE` (and the `@PreUpdate` callback that sets `updatedAt`)
  immediately, so the returned response already contains the new `updatedAt`. Without the
  flush, the `UPDATE` would only run at commit, after the response object was built.

## How-to: add a field to the user

Example: an optional `middleName` (an illustration, not a planned feature).

1. **Migration** — new file `changes/002-add-users-middle-name.yaml` with an `addColumn`
   changeset, included in `db.changelog-master.yaml`. See
   [Adding a new migration](../technical/database-migrations.md#adding-a-new-migration).
2. **Entity** — add the field with `@Setter` and `@Column(name = "middle_name", length = 50)`.
3. **DTOs** — add it to `CreateUserRequest`, `UpdateUserRequest` (with validation, e.g.
   `@Size(max = 50)`) and `UserResponse`. Normalize it in the request constructors if needed
   (`trim(...)`).
4. **Mapper** — copy it in `toEntity`, `updateEntity` and `toResponse`. The compiler will
   point out the `UserResponse` constructor call that needs the new argument.
5. **Tests** — update request bodies in the tests and add assertions for the new field.
6. **Docs** — update [User API](../api/user-api.md) and
   [Database design](../architecture/database-design.md).

## How-to: add an endpoint

1. Add a method to the `UserService` interface and implement it in `UserServiceImpl` with
   the right `@Transactional` setting.
2. Add a controller method that only translates HTTP ⇄ service call and picks the status
   code.
3. Add new DTOs if the request or response shape is new; never return the entity.
4. Throw specific exceptions for error cases (see
   [Exception handling](../technical/exception-handling.md#how-to-add-a-new-error)).
5. Add tests at each level: unit test for the rule, web-layer test for status codes and
   validation, integration test for the full flow.
6. Document it in [User API](../api/user-api.md).

## How-to: add a validation rule

Prefer standard annotations (`@NotBlank`, `@Size`, `@Pattern`, `@Email`, ...). Give
`@Pattern` a readable `message`, because the default message shows the regular expression.

If no standard annotation fits, a custom constraint is two small classes — see
`common.validation.MaxBytes` and `MaxBytesValidator` as a template. Return `true` for
`null` values and combine with `@NotNull`/`@NotBlank` when the field is required.

## Verifying your change

```bash
./gradlew spotlessApply  # formats the code (CI only checks the formatting)
./gradlew build          # compiles, runs all tests and every quality check, builds the jar
```

Then start the application and try the affected endpoints (see
[Local setup](local-setup.md#6-test-the-endpoints)).

Checklist before committing:

- [ ] `./gradlew build` passes (tests, 80 % line coverage, Checkstyle, Spotless, licenses).
- [ ] Branch name and commit messages follow [Git, CI/CD and quality standards](../../../standards/git-and-ci-standards.md#1-branch-names).
- [ ] Schema changes are in a **new** changeset; no applied changeset was edited.
- [ ] No passwords, hashes or personal data in responses, error messages or logs.
- [ ] No `.env` or other secrets staged (`git status`).
- [ ] Documentation in `docs/services/ms-user/` (and, if conventions change, `docs/standards/`) updated.

## Things to keep in mind (current limitations)

These affect how you write code today:

- **No authentication.** Do not assume a "current user" exists; no endpoint knows who is
  calling.
- **`BLOCKED` is only stored.** No code path behaves differently for blocked users.
- **No optimistic locking.** Concurrent updates of the same user overwrite each other.
- **The list is paged, not filterable.** `getAll(Pageable)` sorts only by
  `UserServiceImpl.SORTABLE_FIELDS`; a new sortable field must be added there (and to the
  API documentation). There is no index on `created_at` yet.
- **`findByUsername` / `findByEmail` are unused** repository methods prepared for later
  features.

The complete list is in [README → Current limitations](../README.md#current-limitations).
