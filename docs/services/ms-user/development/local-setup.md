# Local Setup

A step-by-step guide to running ms-user on your machine. Commands are shown for a Unix-like
shell (macOS, Linux, Git Bash on Windows). On Windows Command Prompt or PowerShell, use
`gradlew.bat` instead of `./gradlew` and `copy` instead of `cp`.

## 1. Install the required software

| Software | Version | Needed for | Check |
|---|---|---|---|
| JDK | **25** | Building and running the application | `java -version` |
| Docker Desktop (includes Docker Compose v2) | recent | PostgreSQL and the integration tests | `docker --version` and `docker compose version` |
| Git | any | Getting the code | `git --version` |
| curl or Postman | any | Calling the API (optional) | `curl --version` |

You do **not** need to install Gradle (the wrapper `./gradlew` downloads it) or PostgreSQL
(it runs in Docker).

> **JDK note:** Gradle itself runs on the JDK found via `JAVA_HOME` (or `PATH`). The build
> compiles with a **Java 25 toolchain**; if Gradle cannot find a JDK 25, the build fails
> with a toolchain error. The simplest setup is to point `JAVA_HOME` at a JDK 25.

Make sure Docker Desktop is **running** before continuing (`docker info` must not show an
error).

## 2. Configure the environment

From the project root:

```bash
cp .env.example .env
```

Open `.env` and set a password of your choice:

```properties
DB_HOST=localhost
DB_PORT=5432
DB_NAME=ms_user
DB_USERNAME=ms_user
DB_PASSWORD=choose-a-local-password

SERVER_PORT=8080
```

`.env` is git-ignored; never commit it. All variables are explained in
[Configuration](../technical/configuration.md#environment-variables).

If **port 5432 is already in use** (for example by a locally installed PostgreSQL or another
container), choose another port such as `DB_PORT=5433`. The same value is used by Docker
Compose and by the application.

## 3. Start PostgreSQL

```bash
docker compose up -d --wait
```

`--wait` returns once the container's health check passes. Check it:

```bash
docker compose ps
```

```text
NAME               ...   STATUS                    PORTS
ms-user-postgres   ...   Up 10 seconds (healthy)   127.0.0.1:5432->5432/tcp
```

On the **first** start, PostgreSQL creates the database `ms_user` and the user `ms_user`
from your `.env` values, and stores its data in the Docker volume `ms-user-postgres-data`.

## 4. Database initialization

There is nothing to do by hand. The **tables are created by Liquibase when the application
starts** (next step). You can confirm afterwards:

```bash
docker exec ms-user-postgres psql -U ms_user -d ms_user -c '\dt'
```

```text
 public | databasechangelog     | table | ms_user
 public | databasechangeloglock | table | ms_user
 public | users                 | table | ms_user
```

There is no seed data: the `users` table starts empty.

## 5. Run the application

```bash
./gradlew bootRun
```

The first run downloads Gradle and all dependencies, which takes a while. Startup is
complete when the log shows:

```text
... liquibase.ui : Liquibase: Update has been successful. ...
... com.commercex.MsUserApplication : Started MsUserApplication in 6.158 seconds ...
```

The API now listens on `http://localhost:8080`. Stop it with `Ctrl+C`.

**Alternative — run the jar:**

```bash
./gradlew bootJar
java -jar build/libs/ms-user-0.0.1-SNAPSHOT.jar
```

Run this **from the project root**, otherwise `.env` is not found.

**From IntelliJ IDEA:** run `MsUserApplication`. Make sure the run configuration's working
directory is the project root (the default), so `.env` is picked up.

## 6. Test the endpoints

```bash
# Create a user
curl -i -X POST http://localhost:8080/api/v1/users \
  -H "Content-Type: application/json" \
  -d '{"firstName":"Aysel","lastName":"Mammadova","username":"aysel.m",
       "email":"aysel.mammadova@example.com","password":"Str0ngPass!",
       "phoneNumber":"+994501234567"}'

# List users
curl http://localhost:8080/api/v1/users

# Get one user (use the id from the create response)
curl http://localhost:8080/api/v1/users/<id>

# Block the user
curl -X PUT http://localhost:8080/api/v1/users/<id> \
  -H "Content-Type: application/json" \
  -d '{"firstName":"Aysel","lastName":"Mammadova","username":"aysel.m",
       "email":"aysel.mammadova@example.com","status":"BLOCKED"}'

# Delete the user
curl -i -X DELETE http://localhost:8080/api/v1/users/<id>
```

Expected results and all error cases: [User API](../api/user-api.md).

To check that the password is stored hashed:

```bash
docker exec ms-user-postgres psql -U ms_user -d ms_user \
  -c "select username, left(password, 7) as hash_prefix, status from users;"
```

```text
 username | hash_prefix | status
----------+-------------+--------
 aysel.m  | $2a$10$     | ACTIVE
```

> **Windows + Git Bash:** when you send non-ASCII characters (e.g. `ə`, `ü`) with
> `curl -d`, Git Bash may send them in the Windows code page instead of UTF-8, and the
> service answers `400 Malformed request body`. Use Postman, or put the JSON in a UTF-8
> file and send it with `curl --data-binary @body.json`.

## 7. Run the tests

```bash
./gradlew test
```

Docker must be running: the integration tests start their own temporary PostgreSQL
container (independent of the one from step 3). Details: [Testing](../technical/testing.md).

## 8. Stop and clean up

```bash
docker compose stop          # stop PostgreSQL, keep data
docker compose down          # remove the container, keep data (volume)
docker compose down -v       # remove the container AND all data
```

## 9. Optional: logs in Kibana (ELK)

The ELK stack (Elasticsearch, Logstash, Kibana) collects the application's logs so you can
search them in Kibana. It is optional and separate from `compose.yaml`. How it works:
[Configuration → Logging and the ELK stack](../technical/configuration.md#logging-and-the-elk-stack).

It needs roughly **2–3 GB of memory** in Docker Desktop.

**1. Set the variables in `.env`** (see `.env.example`):

```properties
LOG_FILE=logs/ms-user.log
ELASTIC_PASSWORD=choose-a-password
KIBANA_PASSWORD=choose-another-password
```

**2. Start the stack:**

```bash
docker compose -f compose.elk.yaml up -d --wait
```

The first start downloads about 3 GB of images. When it returns, all containers are
healthy (`ms-user-elasticsearch-setup` and `ms-user-kibana-setup` exit with code 0 on
purpose):

```bash
docker compose -f compose.elk.yaml ps -a
```

**3. Start (or restart) the application** with `./gradlew bootRun`. It now also writes
`logs/ms-user.log` as JSON; Logstash picks up new lines within seconds.

**4. Open Kibana** at <http://localhost:5601> and log in as `elastic` with
`ELASTIC_PASSWORD` (not `KIBANA_PASSWORD`, which is only Kibana's internal user). Kibana
opens on the **ms-user — Logs** dashboard: log counts, levels, logs over time, top loggers
and the latest log lines, with Azerbaijani explanations next to the charts. Nothing has to be
created by hand; the dashboard is imported when the stack starts (see
[Configuration → Kibana dashboard](../technical/configuration.md#kibana-dashboard)).
For free searching use *Discover* (data view `ms-user logs`), for example
`log.level : "ERROR"`.

Every API call adds one line (method, path, status, duration), and creating, updating or
deleting a user adds one more with the user id. To see all lines of one request, copy the
`X-Request-Id` header from the response and search for `http.request.id : "<id>"`.

To check from the command line that logs arrived:

```bash
curl -u elastic:<ELASTIC_PASSWORD> "http://localhost:9200/logs-ms_user-default/_count"
```

**Stop and clean up:**

```bash
docker compose -f compose.elk.yaml stop       # stop the stack, keep the stored logs
docker compose -f compose.elk.yaml down -v    # remove the stack AND all stored logs
```

Set `LOG_FILE=` (empty) again to stop writing the log file. The `logs/` folder is
git-ignored; delete it whenever you like.

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `docker compose up` fails: `required variable DB_NAME is missing a value` (or `DB_USERNAME`, `DB_PASSWORD`) | No `.env` file, or the variable is missing | Create `.env` from `.env.example` (step 2). |
| `Bind for 0.0.0.0:5432 failed: port is already allocated` or `ports are not available` | Another PostgreSQL or container uses the port | Stop the other one, or set `DB_PORT=5433` in `.env` and run `docker compose up -d` again. |
| `failed to connect to the docker API` / `Cannot connect to the Docker daemon` | Docker Desktop is not running | Start Docker Desktop and wait until it is ready. |
| The `ms-user-postgres` container exits right after starting; `docker compose logs postgres` shows `there appears to be PostgreSQL data in: /var/lib/postgresql` | The `ms-user-postgres-data` volume was created by an older version of this project (PostgreSQL 17). PostgreSQL 19 cannot use it. | Local data only: `docker compose down -v`, then `docker compose up -d` (Liquibase recreates the schema; data is lost). To keep data, export it with `pg_dump` from a PostgreSQL 17 container first and import it into the new database. |
| Startup fails: `password authentication failed for user "${DB_USERNAME}"` | `.env` was not found (application started from another directory), so the placeholders were not resolved | Start from the project root, or set the `DB_*` variables in your environment / IDE run configuration. |
| Startup fails: `password authentication failed for user "ms_user"` | The password in `.env` differs from the one the database was **created** with (`POSTGRES_PASSWORD` is only used on the first start) | Use the original password, or reset the database with `docker compose down -v` (deletes data) and start again. |
| Startup fails: `Connection to localhost:5432 refused` | PostgreSQL is not running, or `DB_PORT` points to the wrong port | `docker compose ps`; check `DB_PORT`. |
| Startup fails with a Hibernate **schema validation** error about a missing column or wrong column type | The entity and the database schema differ (e.g. an entity field was added without a Liquibase changeset) | Add the matching changeset (see [Database migrations](../technical/database-migrations.md)). |
| Startup fails with a Liquibase validation error about a changed **checksum** | An already-applied changeset was edited | Revert the edit and put the change in a new changeset. For a purely local database you can also reset it with `docker compose down -v`. |
| Startup hangs at `Waiting for changelog lock....` | A previous run was killed during a migration and left the Liquibase lock set | Release it: `docker exec ms-user-postgres psql -U ms_user -d ms_user -c "UPDATE databasechangeloglock SET locked = false, lockgranted = null, lockedby = null WHERE id = 1;"` |
| `Web server failed to start. Port 8080 was already in use.` | Another application uses port 8080 | Stop it, or set `SERVER_PORT=8081` in `.env`. |
| Build fails with a toolchain error / `Cannot find a Java installation ... languageVersion=25` | No JDK 25 available to Gradle | Install JDK 25 and point `JAVA_HOME` to it. |
| Tests fail with `Could not find a valid Docker environment` | Docker is not running | Start Docker Desktop; then rerun `./gradlew test`. |
| API returns `500` after ~10 seconds | The database became unavailable while the app was running | Start PostgreSQL again (`docker compose up -d`); check the application log for the `ERROR` entry. |
| API returns `415 Unsupported Media Type` | Missing `Content-Type: application/json` header | Add the header. |
| `docker compose -f compose.elk.yaml up` fails: `required variable ELASTIC_PASSWORD is missing a value` (or `KIBANA_PASSWORD`) | The ELK variables are not in `.env` | Add them (step 9). |
| `ms-user-elasticsearch` keeps restarting; `docker logs ms-user-elasticsearch` shows `OutOfMemoryError` or exit code `137` | Docker Desktop has too little memory | Give Docker Desktop more memory (Settings → Resources), at least 4 GB in total. |
| Kibana shows `Kibana server is not ready yet` | Kibana is still starting (can take a minute) | Wait; `docker compose -f compose.elk.yaml up -d --wait` returns only when it is ready. |
| Kibana login fails for `elastic` | `ELASTIC_PASSWORD` was changed after the first start; Elasticsearch keeps the password it was **created** with | Use the original password, or reset with `docker compose -f compose.elk.yaml down -v` (deletes the stored logs). |
| Kibana shows its welcome page instead of the dashboard, or the dashboard is missing | The `kibana-setup` job failed | `docker logs ms-user-kibana-setup`; run `docker compose -f compose.elk.yaml up -d --wait` again. |
| No logs in Kibana | `LOG_FILE` is not set (no `logs/ms-user.log`), the app was started before `LOG_FILE` was set, or the time range in Kibana is too narrow | Check that `logs/ms-user.log` exists and grows; restart the app; widen the time range. `docker logs ms-user-logstash` shows pipeline errors. |
