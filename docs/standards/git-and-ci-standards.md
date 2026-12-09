# Git, CI/CD and Quality Standards

How changes get into CommerceX: branch names, commit messages, pull requests, the
automated checks every pull request must pass, the security scans, and the GitHub settings
that make those checks mandatory. Status labels are explained in
[Engineering standards](engineering-standards.md#status-labels); the decision is
[ADR-021](../architecture/architecture-decisions.md#adr-021-engineering-standards-enforced-in-ci).

All rules below are **Standard** (*Engineering standards brief*) unless marked otherwise.
Where a rule says *Proposed*, the requirement came from the owner but the concrete choice
(a tool, a rule set, a list) was made during implementation and can still be changed.

| Where the rules live | What |
|---|---|
| `.github/scripts/` | Branch name, commit subject / PR title and PR description checks (shell, runnable locally) |
| `.github/workflows/` | The CI workflows (section 6) |
| `build.gradle` | Spotless, Checkstyle, JaCoCo and license check configuration |
| `config/checkstyle/` | Checkstyle rules and path-specific suppressions |
| `config/license/allowed-licenses.json` | Allowed dependency licenses |
| `.github/dependabot.yml` | Dependency update pull requests |
| `.github/rulesets/` | Branch protection, as a ruleset to import into GitHub (section 7) |

## 1. Branch names

Format: **`<type>/<description>`** — no repository or service name in the branch.

| Rule | Example of a violation |
|---|---|
| `type` is one of `feature`, `bugfix`, `hotfix`, `refactor`, `test`, `docs`, `chore` | `feat/add-user`, `fix/x` |
| Exactly one `/`, between type and description | `ms-user/feature/add-user`, `feature/a/b` |
| Description: lowercase letters, numbers and hyphens only | `feature/Add-user`, `feature/add_user`, `feature/add user`, `feature/v1.2` |
| Description not empty, does not start or end with `-` | `feature/`, `feature/-add`, `feature/add-` |
| No consecutive hyphens | `feature/add--user` |
| At most **64** characters in total, including the `/` | |

Valid: `feature/add-user`, `bugfix/fix-validation`, `hotfix/fix-auth`,
`refactor/simplify-user-service`, `test/add-user-tests`, `docs/update-readme`,
`chore/update-dependencies`.

## 2. Commit messages

[Conventional Commits](https://www.conventionalcommits.org/), with a **mandatory scope**:

```text
<type>(<scope>): <Description>
```

| Rule | |
|---|---|
| `type` is one of `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `build`, `ci`, `perf`, `revert` | `style` is **not** allowed |
| `scope` is mandatory: lowercase letters, numbers, `.`, `_`, `-` | `feat(user): …`, `ci(github): …`, `build(gradle): …` |
| One space after `:`, then the description; its **first character is an uppercase letter** | `feat(user): Add …`, not `feat(user): add …` |
| The description is not empty | |
| The subject (first line) has at most **256** characters | |
| Only the subject is checked; the body is free text | |
| A breaking change may add `!` before the colon: `feat(user)!: Remove …` | Conventional Commits syntax |
| Merge commits (`Merge branch …`, "Update branch" on GitHub) are not checked | |

Valid: `feat(user): Add user registration`, `fix(user): Handle duplicate email exception`,
`refactor(user): Simplify user service`, `test(user): Add user service unit tests`,
`docs(user): Update API documentation`.

Note: `git revert` writes `Revert "…"`, which is rejected. Reword it to
`revert(<scope>): Revert …`.

Commits made before these rules (on `main` up to PR #9) do not follow them; only the
commits of new pull requests are checked.

## 3. Pull requests

| Rule | |
|---|---|
| Every change to `main` (and `develop`, once it exists) goes through a pull request. | enforced by the ruleset (section 7) |
| The **title** follows the commit rules of section 2 (type, mandatory scope, uppercase description, ≤ 256 characters). | A squash merge uses the title as the commit subject. Example: `feat(user): Add user registration` |
| The **description** is not empty. The template (`.github/pull_request_template.md`) has the sections **Summary**, **Changes**, **Testing**, **Related Issue**. | HTML comments, headings and empty `-` items do not count: an untouched template fails the check. |
| All required checks (section 6) pass, and the branch is up to date with its target. | enforced by the ruleset |

**Dependabot** pull requests skip the branch name, commit and title checks: Dependabot
chooses its own branch names (`dependabot/…`) and commit messages. Its commits still get a
type and scope (`build(deps): …`, `ci(deps): …`). All other checks apply to them.

## 4. Build and code quality

Every pull request runs `./gradlew clean build` on **JDK 25 (Eclipse Temurin)**, through the
Gradle wrapper. Gradle's `check` task, part of `build`, runs all quality gates, so the
same command enforces everything locally and in CI.

| Gate | Tool | Fails the build when | Status |
|---|---|---|---|
| Java version | Gradle toolchain `JavaLanguageVersion.of(25)`; CI installs Temurin 25 with `actions/setup-java` | — | **Standard** (ADR-002) |
| Compilation | `javac` | any compilation error in main or test code | **Standard** |
| Tests | JUnit 5 (unit, web-layer, integration with Testcontainers) | any test fails | **Standard** |
| Coverage | JaCoCo 0.8.16 | **line** coverage of the whole service is below **80 %** | **Standard** (threshold); configurable, see below |
| Formatting | Spotless 8 with **Palantir Java Format** (4-space indentation, 120 columns), IntelliJ import order, LF line endings | a file is not formatted (`spotlessCheck`) | **Proposed** (formatter choice) |
| Coding conventions | Checkstyle 14 (`config/checkstyle/checkstyle.xml`) | any violation (`maxWarnings = 0`) | **Proposed** (rule set) |
| Unused / duplicate / wildcard imports | Checkstyle `UnusedImports`, `RedundantImport`, `AvoidStarImport` (Palantir also removes unused imports on `spotlessApply`) | any such import | **Standard** |
| Dependency licenses | `com.github.jk1.dependency-license-report` (`checkLicense`) | a runtime dependency has a license that is not allowed | **Proposed** (allowlist), see section 5 |

**Formatting is fixed locally, never in CI.** CI only runs `spotlessCheck`; run
`./gradlew spotlessApply` before committing. Java files are checked out with LF on every OS
(`.gitattributes`), so the check gives the same result on Windows and Linux.

**Checkstyle** checks what a formatter cannot fix — naming (classes, methods, constants,
variables, packages), imports, braces on every `if`/`for`/`while`, empty blocks and catch
blocks, `equals` without `hashCode`, string comparison with `==`, missing `default` in
`switch`, line length (120) and others. It does **not** check layout, which belongs to
Spotless, so the two cannot disagree. Test methods may use the
`method_expectedBehaviourCondition` names of the [testing standards](testing-standards.md#6-test-naming);
production methods are plain camelCase. A justified exception in code:
`@SuppressWarnings("checkstyle:<CheckName>")`; path-wide exceptions go in
`config/checkstyle/suppressions.xml`, each with a comment.

**Coverage.** The threshold is a property with a default of `0.80` in `build.gradle`:

```bash
./gradlew build -PcoverageMinimum=0.85   # one run with a different threshold
```

Change the default in `build.gradle` to change it for everybody. Coverage of `ms-user` when
the gate was introduced: **98.9 %** of lines (183 of 185), 100 % of branches.

**Reports** (GitHub Actions artifacts, kept 14 days, also uploaded when a job fails):
`build-reports` from **Gradle clean build** (all reports, including the license report
`build/reports/dependency-license/index.html`), `test-reports` from **Tests**
(`build/reports/tests/test/index.html`), `coverage-report` from **JaCoCo coverage**
(`build/reports/jacoco/test/html/index.html`) and `checkstyle-report` from **Checkstyle**
(only when it fails). The job summaries show the test counts and the line coverage.

## 5. Security

| Area | How | When | Fails on | Status |
|---|---|---|---|---|
| Vulnerable dependencies (pull requests) | GitHub **Dependency review** (`actions/dependency-review-action`) | every pull request | a new or changed dependency with a known **HIGH** or **CRITICAL** vulnerability | **Standard** |
| Gradle dependency graph | `gradle/actions/dependency-submission` submits the resolved Gradle dependencies to GitHub (GitHub cannot read them from `build.gradle` itself) | every pull request, push to `main`/`develop`, weekly | — (feeds Dependency review and Dependabot alerts) | **Standard** |
| Vulnerability alerts for existing dependencies | Dependabot alerts (repository setting) | continuously | — (alert) | **Standard** |
| Dependency updates | Dependabot version updates (`.github/dependabot.yml`), Gradle and GitHub Actions, weekly, grouped; **never merged automatically** | weekly | — | **Standard**; grouping **Proposed** |
| Secrets in the code (CI) | **Gitleaks** 8.30.1 (pinned binary, SHA-256 verified), `--redact` | pull requests: their commits; pushes and weekly: full history | any finding; values are never printed | **Standard** |
| Secrets (GitHub) | GitHub secret scanning and push protection (repository setting) | on every push | push protection blocks the push | **Standard** |
| SAST | **CodeQL** (`java-kotlin`, `security-extended` queries), code compiled with Gradle on JDK 25 | pull requests and pushes to `main`/`develop`, weekly | results appear under *Security → Code scanning*; whether an alert blocks a merge is set in the ruleset (section 7) | **Standard** |
| Dependency licenses | `./gradlew checkLicense` (part of `build`), report in `build/reports/dependency-license/` | every build | a runtime dependency whose license is not in the allowlist | **Standard** (check); **Proposed** (allowlist) |
| Hard-coded credentials | Secrets only from environment variables / git-ignored `.env` (ADR-009); `.env` and `.env.*` are git-ignored except `.env.example` | — | Gitleaks / secret scanning | **Standard** |

### License allowlist (Proposed)

`config/license/allowed-licenses.json` lists the licenses the runtime dependencies may have.
The list was **derived from the dependencies in use** when the check was introduced; it is
not a legal policy. Licenses that are not plain permissive are allowed **only for the
modules that use them today**, so a new dependency with such a license fails the build and
needs a decision:

| License | Allowed for | Note |
|---|---|---|
| Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, EPL-2.0 | all modules | permissive / weak copyleft |
| LGPL-2.1 | `ch.qos.logback:*` | Logback is dual-licensed EPL-1.0 / LGPL-2.1 |
| GPL-2.0 with Classpath Exception | `jakarta.*` | Jakarta EE API jars |
| **Functional Source License 1.1 (FSL-1.1-ALv2)** | `org.liquibase:liquibase-core` only | **Open question:** Liquibase 5 is not under an OSI open-source license. FSL allows internal use such as running migrations but restricts competing commercial use; each version becomes Apache-2.0 two years after release. The owner should confirm this is acceptable. |

To allow a license, add `{ "moduleLicense": "<name as in the report>" }` (optionally with
`"moduleName": "<regex>"`) to the JSON file. The exact names are in
`build/reports/dependency-license/licenses.csv`.

### When a secret is found

Treat a pushed secret as **leaked**: rotate it first, then remove it from the history. A
false positive can be allowed with a `.gitleaks.toml` or `.gitleaksignore` file in the
repository root.

## 6. CI workflows

All workflows live in `.github/workflows/`, run for pull requests targeting `main` or
`develop`, declare minimal `permissions`, pin every action to a full commit SHA (the
version is in a comment; Dependabot updates both) and cancel superseded pull request runs.

| Workflow | Job (= status check name) | Trigger | What it does |
|---|---|---|---|
| `standards.yml` | **Branch name** | pull request | `check-branch-name.sh` on the head branch |
| | **Commit messages** | pull request | `check-commit-subject.sh` on every non-merge commit of the pull request (read from the GitHub API) |
| | **PR title** | pull request (also when edited) | `check-commit-subject.sh` on the title |
| | **PR description** | pull request (also when edited) | `check-pr-description.sh` on the description |
| `build.yml` | **Gradle clean build** | pull request, push to `main`/`develop`, manual | `./gradlew clean build` on Temurin 25 with Docker (Testcontainers): compilation, all tests and every quality gate; uploads `build-reports` |
| | **Tests** | same | `./gradlew test`: all tests (unit, web-layer, integration); uploads `test-reports` |
| `code-quality.yml` | **Checkstyle** | same | `./gradlew checkstyleMain checkstyleTest` |
| | **Spotless check** | same | `./gradlew spotlessCheck` (never `spotlessApply`) |
| | **JaCoCo coverage** | same | `./gradlew test jacocoTestReport jacocoTestCoverageVerification`: line coverage ≥ 80 %; uploads `coverage-report` |
| `security.yml` | **Dependency review** | pull request (push / weekly: graph submission only) | submits the Gradle dependency graph, then reviews the dependency changes |
| | **Secret scan** | pull request, push, weekly | Gitleaks |
| `codeql.yml` | **CodeQL (java)** | pull request, push, weekly | CodeQL analysis |

Every job that runs Gradle uses the local composite action `.github/actions/setup-build`
(Temurin JDK 25 + Gradle with wrapper validation and the open-source cache).

**Gradle cache: one writer.** All jobs share one cache entry (Gradle user home; the key is a
hash of the build files), and an entry is never overwritten. Only **Gradle clean build** on a
push to `main` writes it (`write-cache: 'true'`), because it is the only job that downloads
every dependency; all other jobs, the dependency graph submission included, only read it.
Otherwise the first job to finish wins: when that was the graph submission (POMs, no jars),
every later job downloaded all jars from Maven Central again, and the parallel jobs were
throttled with `429 Too Many Requests`. If a cache entry is ever incomplete, delete it
(`gh cache delete <key>`); the next push to `main` writes a new one.

**Why the quality gates are separate jobs.** Each job is its own status check, so each gate
can be required on its own in the ruleset and a failure is visible by name on the pull
request. **Gradle clean build** still runs everything, so it alone proves that the build
passes exactly as it does locally. The price is that the tests run three times per pull
request (Gradle clean build, Tests, JaCoCo coverage), in parallel jobs; for a public
repository the runner minutes are free.

**SHA-256 repository.** This repository uses SHA-256 object ids (64-character commit ids).
`actions/checkout` supports that since v6.0.3 (it detects the format from the commit id);
v5 tried to fetch the 64-character id as a branch name and failed with
`couldn't find remote ref`. Do not downgrade `actions/checkout` below v6.0.3.

## 7. Repository settings (configured in GitHub, not by the workflows)

Workflows only **report** results. Making them mandatory, and blocking direct pushes, is
done with a **ruleset** in the repository settings. This cannot be done from the
repository files; the owner configures it once.

### Ruleset for `main` and `develop`

The file `.github/rulesets/protect-main-and-develop.json` contains the ruleset below. Import
it: **Settings → Rules → Rulesets → New ruleset → Import a ruleset**, choose the file,
review, **Create**. Or create it by hand:

| Setting | Value | Requirement |
|---|---|---|
| Ruleset name | `Protect main and develop` | |
| Enforcement status | **Active** | |
| Bypass list | empty (nobody, not even admins) | |
| Target branches | **Include default branch**; **Include by pattern** `develop` | |
| Restrict deletions | ✔ | branch deletion restricted |
| Block force pushes | ✔ | no force pushes |
| Require a pull request before merging | ✔ — required approvals: **0** (see below); dismiss stale approvals on push ✔; require conversation resolution ✔ | no direct pushes; merging needs a pull request |
| Require status checks to pass | ✔ — **Require branches to be up to date before merging** ✔; checks (source *GitHub Actions*), see the table below | checks must pass; branch up to date |
| Require code scanning results (optional) | CodeQL, alerts *High or higher*, security alerts *High or higher* | blocks merging when CodeQL finds new serious issues |

Required status checks (owner decision, 2026-12-07):

| Required check | Why it is required |
|---|---|
| `Branch name` | The branch follows the naming convention. |
| `PR title` | The title is in Conventional Commits format. |
| `PR description` | The description is not empty. |
| `Commit messages` | Every commit follows the commit convention. |
| `Gradle clean build` | The project compiles and the full build passes. |
| `Tests` | All tests pass. |
| `Checkstyle` | The Java coding conventions are not violated. |
| `Spotless check` | The code is formatted. |
| `JaCoCo coverage` | Line coverage is at least 80 %. |
| `Dependency review` | No dependency with a HIGH or CRITICAL vulnerability is merged. Needs the **dependency graph** to be enabled (below); without it this check always fails. |
| `Secret scan` | No secret or API key is committed by accident. |

`CodeQL (java)` runs on every pull request but is not a required check; add it to the list
to make it one.

The status check names only appear in the selection list after each workflow has run once
(open a pull request first). **Required approvals are 0** because the repository has a single
maintainer and GitHub does not let authors approve their own pull requests; raise it when a
second reviewer joins.

### Other settings

| Setting | Where | Value |
|---|---|---|
| Dependency graph | Settings → Advanced Security (or Code security) | **Enabled** — it was off in this repository; `Dependency review` fails with "The Dependency graph is disabled for this repository" until it is on |
| Dependabot alerts and security updates | same page | Enabled |
| Secret scanning and push protection | same page | Enabled (free for public repositories) |
| Code scanning | same page | **Advanced** setup (this `codeql.yml`); the *default setup* must stay **disabled** |
| Workflow permissions | Settings → Actions → General | *Read repository contents and packages permissions* (workflows request more per job) |
| Pull request merge options | Settings → General | Optional: allow only squash merging, so the validated PR title becomes the commit subject on `main` |

**Secrets:** none are needed. All workflows use the automatic `GITHUB_TOKEN`.

## 8. Running the checks locally

Requirements: JDK 25 (`JAVA_HOME`), Docker running (integration tests), Git Bash on Windows
for the scripts.

```bash
./gradlew clean build                 # everything CI's "Gradle clean build" runs
./gradlew spotlessApply               # fix formatting (do this before committing)
./gradlew spotlessCheck               # formatting only
./gradlew checkstyleMain checkstyleTest
./gradlew test jacocoTestReport       # report: build/reports/jacoco/test/html/index.html
./gradlew jacocoTestCoverageVerification
./gradlew checkLicense                # report: build/reports/dependency-license/index.html

# Git conventions
.github/scripts/check-branch-name.sh "$(git branch --show-current)"
.github/scripts/check-commit-subject.sh "feat(user): Add user registration"
git log --no-merges --format=%s origin/main..HEAD | while read -r s; do .github/scripts/check-commit-subject.sh "$s"; done
PR_BODY="$(cat description.md)" .github/scripts/check-pr-description.sh
```

Each script exits with `0` when valid and `1` when not, and prints every broken rule:

```console
$ .github/scripts/check-branch-name.sh feature/Add_user
Invalid branch name 'feature/Add_user':
  - description contains uppercase letters
  - description contains underscores
Expected <type>/<description>, e.g. feature/add-user, bugfix/fix-validation, docs/update-readme.

$ .github/scripts/check-commit-subject.sh "feat: add user"
Invalid subject 'feat: add user':
  - scope is missing: write <type>(<scope>): ..., e.g. feat(user): ...
  - description must start with an uppercase letter right after ': ' (found 'a')
Example: feat(user): Add user registration
```

To fix commit subjects on a branch: `git rebase -i origin/main`, mark the commits with
`reword`, then `git push --force-with-lease` (force pushes are only blocked on `main` and
`develop`).

## 9. Limitations

| Limitation | Effect |
|---|---|
| Branch protection is a GitHub setting | Nothing is enforced until the ruleset in section 7 is created. |
| Dependency review, CodeQL, secret scanning | Free for **public** repositories. If the repository becomes private, they need GitHub Code Security / Secret Protection (GitHub Advanced Security); the workflows would then fail or show no results. |
| Dependabot does not update versions written as plain strings | Checkstyle `toolVersion`, JaCoCo `toolVersion`, `palantirJavaFormat('…')` in `build.gradle` and `GITLEAKS_VERSION`/`GITLEAKS_SHA256` in `security.yml` are updated by hand. |
| Dependabot pull requests and `Dependency review` | Its submission step needs `contents: write`. Workflows triggered by Dependabot receive a token with reduced permissions; if the step fails on a Dependabot pull request, re-run it or merge after checking the Dependabot alert details. |
| Pull requests from forks | Receive a read-only token; `Dependency review` cannot submit the dependency graph for them. The repository currently has no outside contributors. |
| Validation scripts run from the pull request | A pull request that changes `.github/scripts/` is checked by its own version of the scripts; review such changes carefully. |
| Coverage is measured for the whole service | A new class with poor coverage passes as long as the total stays above 80 %. |
