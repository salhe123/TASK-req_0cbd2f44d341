# Construction Drawing Viewer

Offline-capable drawing viewer for construction field teams. Supports DXF/SVG blueprints, markups, revision tracking, and per-project access control.

> **Default deployment: embedded Postgres, JDK-only.**
>
> Out of the box, `java -jar viewer.jar` launches a real PostgreSQL inside
> this JVM's process tree (Zonky `embedded-postgres`), persists data under
> `FILE_STORAGE_ROOT`, and exposes `pg_dump`/`pg_restore` from the same
> install — one command, JDK as the only external dependency. This matches
> the prompt's "single-command + no external service" contract.
>
> **Opt-in: external Postgres for team / fleet use.** Set `DB_URL` (or
> `VIEWER_EMBEDDED_DB=false`) to point at an operator-managed PostgreSQL 16
> instance. See `CONTRACT_CHANGES.md` CC-01 for the rationale.
>
> DXF files are converted to SVG at import time using a bounded entity
> subset; skipped entity counts are surfaced in the import response
> (`CONTRACT_CHANGES.md` CC-02).

## Deployment

### Requirements

| Dependency | Version | Notes |
|---|---|---|
| Java (JDK) | 17+ | Runtime for the application JAR |
| PostgreSQL | 16 | Local or embedded instance (see below) |

### Building `viewer.jar`

The `frontend` Maven profile bundles the Angular SPA into the Spring Boot JAR
so one artifact serves both the API and the UI:

```bash
# One-time: install Node if the -Pfrontend profile should run Angular build
# (requires Node 18+; see frontend/package.json engines)

cd backend
mvn -B -Pfrontend clean package
# → backend/target/viewer.jar   (executable Spring Boot fat JAR)
```

Without the `frontend` profile the JAR contains the API only — useful for
CI/API-only testing. The tests are run separately via `./run_tests.sh` at the
repo root, which orchestrates backend/API/frontend/E2E suites in Docker.

### Embedded-Postgres mode (zero external install)

```bash
# One process, no PostgreSQL package required on the host.
VIEWER_EMBEDDED_DB=true \
FILE_STORAGE_ROOT=/var/viewer \
java -jar viewer.jar
```

The Postgres data directory lives under `${FILE_STORAGE_ROOT}/embedded-pg`
and survives restarts. The embedded process registers a JVM shutdown hook
so `Ctrl-C` stops both the application and Postgres cleanly. Backup /
restore via `pg_dump` / `pg_restore` use the binaries that Zonky extracts
alongside the Postgres runtime, so no PATH setup is required.

### Single-host deployment (recommended for job-site laptops)

Run PostgreSQL locally alongside the application. On macOS:

```bash
# Install and start PostgreSQL
brew install postgresql@16
brew services start postgresql@16
createdb viewer

# Point the app at the local instance (not the docker-compose default)
export DB_URL=jdbc:postgresql://localhost:5432/viewer
export DB_USER=$(whoami)
export DB_PASSWORD=
```

On Linux (Debian/Ubuntu):

```bash
apt-get install -y postgresql-16
pg_ctlcluster 16 main start
createuser --superuser viewer
createdb -O viewer viewer

export DB_URL=jdbc:postgresql://localhost:5432/viewer
export DB_USER=viewer
export DB_PASSWORD=viewer
```

### Start the application

```bash
java -jar viewer.jar
```

The SPA is served at `http://localhost:8080`.

### Configuration

Set these environment variables before starting:

| Variable | Default | Description |
|---|---|---|
| `ADMIN_USERNAME` | `admin` | Bootstrap admin username |
| `ADMIN_PASSWORD` | *(required for production)* | **Must be set.** On a fresh boot with no admin yet, the application refuses to start unless `ADMIN_PASSWORD` is supplied. For dev/CI convenience you can instead set `VIEWER_ALLOW_DEFAULT_ADMIN=true` to allow the legacy `admin / admin` seed (then rotate the password immediately). |
| `VIEWER_ALLOW_DEFAULT_ADMIN` | `false` | Opt-in for the legacy default `admin / admin` seed. Leave unset in production. |
| `DB_URL` | `jdbc:postgresql://db:5432/viewer` | PostgreSQL JDBC URL. For local single-host deployment set to `jdbc:postgresql://localhost:5432/viewer`. |
| `DB_USER` | `viewer` | DB username |
| `DB_PASSWORD` | `viewer` | DB password |
| `FILE_STORAGE_ROOT` | `/var/viewer/files` | Directory for uploaded drawings |
| `BACKUP_DIR` | `/var/viewer/backups` | Directory for pg_dump backups |
| `VIEWER_COOKIE_SECURE` | `false` | Set to `true` when serving over HTTPS so the session cookie is only transmitted over TLS |
| `VIEWER_BIND_ADDRESS` | `127.0.0.1` | Interface the API binds to. Set to `0.0.0.0` for container / LAN deployments (docker-compose does this automatically) |
| `VIEWER_EMBEDDED_DB` | `false` | If `true`, launch an embedded Postgres inside the JVM and override `DB_URL`/`DB_USER`/`DB_PASSWORD` accordingly |
| `VIEWER_TRUST_FORWARDED_FOR` | `false` | If `true`, honour the `X-Forwarded-For` header for audit source IP. Only enable behind a trusted reverse proxy |

> **Security**: Always set `ADMIN_PASSWORD` to a strong value. The application logs a warning if it detects the default password is in use.

### Docker Compose (development/CI)

```bash
docker compose up
```

Starts PostgreSQL, the API, and all test runners.

## Running tests

```bash
./run_tests.sh
```

Runs all four test stages: backend unit, frontend component, API integration, and Playwright E2E.

## Backup and restore

Trigger a manual backup via the admin API:

```bash
curl -X POST http://localhost:8080/api/admin/backups/run-now \
  -H "Cookie: VIEWER_SESSION=<session>" \
  -H "X-XSRF-TOKEN: <token>"
```

To restore from a backup, stop the application and run:

```bash
java -jar viewer.jar --restore=/var/viewer/backups/backup-2026-04-21.dump \
                     --restored-by=admin
```

Then restart normally: `java -jar viewer.jar`.

## Deployment model

The application has **one authoritative default deployment path** plus
two opt-in alternatives. Pick exactly one.

### Default: embedded Postgres (single JAR, JDK only)

```bash
java -jar viewer.jar
```

With no configuration the JAR boots a real PostgreSQL 16 instance inside
this JVM's process tree via Zonky `embedded-postgres`. Data persists
under `FILE_STORAGE_ROOT/embedded-pg`, `pg_dump` / `pg_restore` are
invoked from the embedded install, and the server binds to `127.0.0.1`.
This matches the prompt's "single command, no external service, JDK
only" contract.

### Opt-in A: external Postgres for team / fleet use

Set `DB_URL` (and `DB_USER` / `DB_PASSWORD`) — or equivalently set
`VIEWER_EMBEDDED_DB=false` — to point at an operator-managed PostgreSQL
16 instance. Typical single-host laptop setup (see command recipes in
"Single-host deployment" above):

```bash
DB_URL=jdbc:postgresql://localhost:5432/viewer \
DB_USER=viewer DB_PASSWORD=viewer \
java -jar viewer.jar
```

### Opt-in B: docker-compose (CI + team demos)

`docker compose up` starts the app + a companion `postgres:16-alpine`
container. The compose file sets `VIEWER_BIND_ADDRESS=0.0.0.0`,
`VIEWER_ALLOW_DEFAULT_ADMIN=true`, and points `DB_URL` at the bundled
Postgres so the stack boots cleanly without extra env configuration.
See `docker-compose.yml` and `CONTRACT_CHANGES.md` for the rationale.

### Operational notes

- **Network binding:** default is `127.0.0.1`; override via
  `VIEWER_BIND_ADDRESS=0.0.0.0` when running in a container or exposing
  the API on the LAN. Pair `VIEWER_COOKIE_SECURE=true` with TLS
  termination.
- **`FILE_STORAGE_ROOT`** (default `/var/viewer/files`) holds uploaded
  DXF/SVG drawings and generated thumbnails. DXF uploads are converted
  to SVG at import with per-layer `<g data-layer="…">` groups so the
  Angular canvas renders without a client-side DXF parser.
- **`BACKUP_DIR`** (default `/var/viewer/backups`) holds `pg_dump`
  archives from the scheduled backup job. Restore is CLI-only:
  `java -jar viewer.jar --restore=<file> --restored-by=<username>`.
