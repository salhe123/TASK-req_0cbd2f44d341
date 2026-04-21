# Construction Drawing Viewer & Markup Management System — System Design Document

## 1. Overview

The Construction Drawing Viewer & Markup Management System is an air-gapped fullstack application for project-based blueprint organization, interactive 2D CAD rendering, layered annotation workflows, revision tracking with side-by-side comparison, comprehensive audit logging, and role-based access governance — purpose-built for construction superintendents and field technicians using a rugged laptop in a job-site trailer with zero internet dependency.

An Angular single-page application drives the viewer and markup experience; a Spring Boot backend packages the entire system into a **single executable JAR**, serving the Angular bundle as static resources on `localhost:8080`; embedded PostgreSQL persists all state including drawing metadata, markups, revisions, and an append-only audit ring buffer.

Primary roles: **Administrator**, **Viewer**. The system runs on one host with no outbound network dependencies and requires only a JDK and a single launch command.

---

## 2. Architecture

### 2.1 Technology Stack

| Layer | Technology |
|-------|------------|
| Frontend SPA | Angular 17, RxJS, Angular Router, HTML5 Canvas |
| Build tooling | Angular CLI, packaged into Spring Boot `static/` at build time |
| Backend HTTP | Spring Boot 3.x (embedded Tomcat) |
| DB access | Spring Data JPA + Hibernate, HikariCP connection pool |
| Migrations | Flyway |
| Database | PostgreSQL (local, filesystem data directory) |
| Password Hashing | BCrypt (cost factor 12) via `spring-security-crypto` |
| Session Management | Server-side session rows + HTTP-only secure cookies |
| CAD Parsing | `kabeja` (DXF → layer/header extraction), Java XML parser (SVG) |
| Rendering | Client-side HTML5 Canvas; server-side PNG via `java.awt` + Batik |
| Backups | Scheduled `pg_dump` to a configured local directory |
| Deployment | Single executable JAR — `java -jar viewer.jar` |
| Logging | SLF4J + Logback JSON encoder; append-only audit table |

### 2.2 High-Level Architecture

```text
Angular SPA (served as static resources by Spring Boot)
        |
        | REST / JSON over HTTP (same origin: localhost:8080)
        v
Spring MVC DispatcherServlet
        |
        v
Filters: Session → RateLimit (120/min) → RBAC → Audit → ErrorAdvice
        |
        v
Controller Layer (per resource)
        |
        v
Service Layer
  ├─ Project & Assignment service
  ├─ Drawing import (format validation, SHA-256, revision numbering)
  ├─ Viewer state (pan/zoom/layers/rotation persistence)
  ├─ Markup service (pins, sketches, highlights, PNG export)
  ├─ Revision service (slider, compare, retention)
  ├─ Audit service (ring-buffer writes, filtered reads)
  └─ Backup/Restore service (pg_dump scheduling, CLI restore)
        |
        v
Spring Data JPA → PostgreSQL + local filesystem artifact store
```

### 2.3 Backend Module Structure

- `auth` — local login, BCrypt verify, lockout, session issuance, idle expiry
- `projects` — project CRUD, Viewer assignments, 50-user cap
- `drawings` — batch import, format validation, SHA-256 dedup, layer extraction, metadata
- `revisions` — revision numbering, 10-cap eviction, compare endpoint
- `viewer` — viewer-state persistence, measurement tool
- `markups` — pins, sketches, highlight rectangles, carry-over, PNG export
- `audit` — append-only ring buffer (10,000 rows), filtered queries, exports
- `admin` — users, assignments, retention policy, backup console
- `common` — error envelope, pagination, validators, masking helpers

### 2.4 Frontend Module Structure

- `views/login` — username/password form with lockout feedback
- `views/admin-dashboard` — all projects list, user management, batch import
- `views/viewer-dashboard` — assigned projects, sheet index with thumbnails
- `views/drawing-viewer` — HTML5 Canvas component with pan/zoom, layer panel, measurement tool, markup toolbar
- `views/revision-compare` — split-pane side-by-side canvas
- `views/audit` — filterable log viewer (admin only)
- `services/` — `AuthService`, `DrawingService`, `MarkupService`, `ViewerStateService`, `AuditService`
- `canvas/` — renderer, viewport transform, hit-testing, snap-to-grid overlay

---

## 3. Security Model

### 3.1 Authentication

- Local username + password only (no external IdP, fully offline)
- BCrypt hashing at cost factor 12
- Lockout: 5 failed attempts in a rolling 30-minute window sets `locked_until = now() + 30 min`
- Sessions: opaque token in HTTP-only cookie, backed by a `sessions` table
- Idle expiry: any request where `now() - last_activity_at > 60 min` returns `SESSION_EXPIRED`
- Concurrent sessions per user are allowed; all can be revoked by admin

### 3.2 Roles & Permissions (RBAC) — addresses Q5

| Role | Scope |
|------|-------|
| Administrator | Full access; manages users, projects, assignments, retention, backups, audit |
| Viewer | Read drawings and author markups **only** on projects listed in `project_assignments` |

Data-level enforcement:
- Every drawing/revision/markup query joins `project_assignments` for Viewers
- Unauthorized id lookups return **404** (not 403) to prevent enumeration
- User cap: **50 active accounts** — creating a 51st returns `USER_LIMIT_EXCEEDED`

### 3.3 Request Hardening

- CSRF: double-submit cookie token on all state-changing requests
- XSS: Angular template binding + `Content-Security-Policy` and `X-Content-Type-Options: nosniff`
- SQL injection: all DB access via JPA parameterized queries
- Rate limit: **120 requests / minute per authenticated user**, rolling 60s window in-memory counter; beyond → 429 with `Retry-After`
- Path traversal: backup paths validated against a configured root; filesystem artifact paths derived only from ids

### 3.4 Data Handling

- Password hashes never returned from any API; masked to `***MASKED***` in audit exports
- Audit logs append-only; trigger-based FIFO eviction keeps exactly 10,000 most recent rows
- Uploaded files stored under a configured root in `<root>/<project_id>/<drawing_id>/<revision_id>.<ext>`; orphan prevention via reference counts on project delete

---

## 4. Core Modules

### 4.1 Project, User, and Assignment Management

- Administrator creates projects (name, description, default unit, retention threshold)
- Batch user creation with role selection; enforced 50-user cap
- `project_assignments(user_id, project_id)` gate all Viewer access
- Viewers see only their assigned projects on the dashboard; admins see all
- Every mutation writes an audit row (`PROJECT_CREATED`, `ASSIGNMENT_CHANGED`, etc.)

### 4.2 Batch Drawing Import — addresses Q1

**Endpoint:** `POST /projects/{id}/drawings:batch-import` — multipart with up to 200 files.

**Per-file pipeline:**
1. Format validation — DXF magic bytes + section markers, or SVG with `<svg>` root
2. SHA-256 hash of raw bytes
3. Identity extraction — `sheet_number` from DXF `$SHEETNAME` header, SVG `<title>`, or filename stem (case-insensitive within project)
4. Deduplication lookup in `drawing_revisions.file_sha256` scoped to `project_id`
5. Decision:
   - New sheet → create `drawings` row with `revision_number = 1`
   - Same sheet + same hash → reject as `DUPLICATE_REVISION`
   - Same sheet + new hash → append revision, capped at 10 (oldest non-pinned auto-soft-deleted)
6. Persist layers from DXF `LAYER` table into `drawing_layers`
7. Write file to `<root>/<project_id>/<drawing_id>/<revision_id>.<ext>`
8. Generate thumbnail PNG (server-side rasterize at 256px width)
9. Emit `FILE_IMPORTED` audit row

**Batch response** — per-file status array:

| Status | Meaning |
|--------|---------|
| `ACCEPTED` | New drawing or new revision created |
| `DUPLICATE_REVISION` | SHA-256 matches existing revision of same sheet |
| `INVALID_FORMAT` | Failed magic-byte / XML validation |
| `REVISION_LIMIT_EXCEEDED` | 10 pinned revisions already exist |

Individual failures do not abort the batch. Successful files commit in a single transaction.

### 4.3 2D Viewer Canvas & Measurement — addresses Q2

**Rendering:**
- HTML5 Canvas viewport inside Angular component
- Pan via pointer drag, zoom via mouse wheel — clamped `[10%, 2000%]`
- Rotation via toolbar buttons — one of `{0, 90, 180, 270}` degrees
- Fit-to-screen computes transform from drawing bounding box and viewport
- Snap-to-grid is a client-only visual aid; server ignores snap hints on measurements

**Layer toggle sidebar:**
- Rendered from `drawing_layers` rows extracted at import
- Per-layer checkbox controls visibility and persists in `viewer_states.hidden_layers`

**Viewer state persistence (`viewer_states`):**
- Keyed by `(user_id, drawing_id)`
- Fields: `zoom_percent`, `pan_x`, `pan_y`, `rotation_degrees`, `hidden_layers[]`, `snap_enabled`
- Updates debounced at 1 Hz via `PUT /drawings/{id}/viewer-state`
- Server clamps zoom and rotation; invalid values return 400

**Measurement tool:**
- Client sends two canvas-coordinate points + `drawing_revision_id`
- Server applies stored scale (`drawings.native_unit`) with `BigDecimal` math
- Returns `{distance_value, unit}`:
  - Imperial: feet-and-inches to the nearest 1/16" (`12' 3½"`)
  - Metric: millimeters
- If `native_unit = UNITLESS`, falls back to project-level default set at project creation

### 4.4 Markup Annotations — addresses Q3

**Types & geometry schemas (JSONB):**

| Type | Geometry | Extra |
|------|----------|-------|
| `PIN` | `{x, y}` | `note_text` ≤ 500 chars; color locked to `RED` |
| `SKETCH` | `{stroke_width, points: [{x, y}, ...]}` (≤ 2000 points) | color ∈ {RED, BLUE, GREEN, BLACK} |
| `HIGHLIGHT_RECT` | `{x, y, width, height}` | color ∈ {RED, BLUE, GREEN, BLACK} |

**Revision binding:**
- Markups are bound to a specific `drawing_revision_id` — creating a new revision does **not** auto-copy markups
- Explicit `POST /markups:copy-to-revision` duplicates rows with new parent; `copied_from_markup_id` retains traceability

**Group toggle:** client-only; markup visibility is not persisted — only individual markup existence is.

**PNG export:**
- `POST /drawings/{revision_id}/export` with `{visible_layers[], include_markups, zoom_percent, rotation}`
- Server rasterizes the vector drawing via Batik (SVG) or kabeja → AWT (DXF)
- Composites markups in z-order: `HIGHLIGHT_RECT` < `SKETCH` < `PIN`
- Returns `image/png` stream; client triggers local save
- Writes `MARKUP_EXPORTED` audit row

Every create/edit/delete writes a `MARKUP_ADDED` / `MARKUP_EDITED` / `MARKUP_DELETED` audit row with a geometry hash.

### 4.5 Revisions, Comparison, and Retention — addresses Q4

**Revision status:** `drawing_revisions.status ∈ {ACTIVE, SOFT_DELETED, PINNED}`.
- Revision slider and comparison only surface `ACTIVE` and `PINNED`
- Administrators view `SOFT_DELETED` in a dedicated Archive panel

**10-revision cap:**
- Enforced at import — if 10 non-soft-deleted revisions exist, the oldest non-`PINNED` is soft-deleted first
- Pinned revisions are never auto-soft-deleted; they count against the cap

**Retention job (scheduled nightly 02:00 local):**
- Per-project threshold (default 365 days, range 30–3650, or disabled)
- Soft-deletes revisions older than threshold **except** the two most recent `ACTIVE` and all `PINNED`
- Writes `RETENTION_APPLIED` audit row per drawing affected

**Filesystem reaper (nightly 03:00 local):**
- Hard-deletes files for revisions soft-deleted > 30 days
- Skips any revision referenced by live markups or pending audit queries

**Comparison endpoint:**
- `GET /drawings/{id}/compare?left={rev_id}&right={rev_id}`
- Validates both revisions belong to the drawing and are visible to caller
- Returns metadata + render URLs for both
- Client renders split-pane via two canvases; server does not composite
- Writes `REVISION_COMPARED` audit row

### 4.6 Audit Trail — addresses Q5

Append-only `audit_logs` with a strict **10,000-row cap** enforced by a `BEFORE INSERT` trigger that FIFO-evicts the oldest row when the count would exceed.

**Covered actions:**
`USER_LOGIN`, `USER_LOGOUT`, `USER_LOGIN_FAILED`, `USER_LOCKED`, `DRAWING_OPENED`, `FILE_IMPORTED`, `MARKUP_ADDED`, `MARKUP_EDITED`, `MARKUP_DELETED`, `MARKUP_EXPORTED`, `REVISION_COMPARED`, `PROJECT_CREATED`, `PROJECT_DELETED`, `ASSIGNMENT_CHANGED`, `RETENTION_APPLIED`, `BACKUP_CREATED`, `BACKUP_RESTORED`.

**Filters:** `actor_user_id`, `project_id`, inclusive `date_from` / `date_to`.

**Masking:** password hashes and session tokens rewritten to `***MASKED***` in any admin view or export.

### 4.7 Backup & Restore

**Scheduled backups:**
- Nightly (default 01:00 local, cron-configurable) invoking `pg_dump` → `backup_YYYYMMDD_HHMMSS.dump`
- Output directory validated against configured root (no path traversal)
- `BACKUP_CREATED` audit row with file path, size, and elapsed time

**Restore (Administrator only, JAR stopped):**
- CLI flag: `java -jar viewer.jar --restore=<file> --restored-by=<username>`
- On next normal boot, writes `BACKUP_RESTORED` audit row with backup filename and admin id
- Flyway checks schema compatibility before accepting the restored DB

---

## 5. Data Model

Primary keys are UUID v4. Timestamps are `TIMESTAMPTZ` in UTC.

**Identity & access:**
- `users` — id, username, password_hash (BCrypt), failed_attempts, locked_until, last_activity_at, is_active, role
- `sessions` — id, user_id, token_hash, issued_at, last_activity_at, expires_at, revoked_at, source_ip
- `project_assignments` — user_id, project_id (composite PK)
- `audit_logs` — id, actor_user_id, action, resource_type, resource_id, source_ip, before_json, after_json, created_at (append-only, 10,000-row FIFO)

**Projects & drawings:**
- `projects` — id, name, description, default_unit, retention_days, created_at, created_by
- `drawings` — id, project_id, sheet_number, title, discipline, sheet_size, native_unit
- `drawing_revisions` — id, drawing_id, revision_number, file_sha256, file_path, uploaded_at, uploaded_by, status (`ACTIVE`|`SOFT_DELETED`|`PINNED`), thumbnail_path
- `drawing_layers` — id, drawing_revision_id, layer_name, color_rgb, default_visible
- `viewer_states` — user_id, drawing_id (composite PK), zoom_percent, pan_x, pan_y, rotation_degrees, hidden_layers (JSONB), snap_enabled, updated_at

**Markups:**
- `markups` — id, drawing_revision_id, author_user_id, type (`PIN`|`SKETCH`|`HIGHLIGHT_RECT`), geometry_json, note_text, color, copied_from_markup_id, created_at, updated_at, deleted_at

**Backups:**
- `backup_archives` — id, file_path, size_bytes, created_at
- `restore_events` — id, archive_id, administrator_user_id, started_at, finished_at, outcome

**High-selectivity indexes:**
- `(project_id, discipline, uploaded_at)` composite on `drawing_revisions` (accelerates filtered queries)
- `(drawing_id, revision_number)` UNIQUE on `drawing_revisions`
- `(project_id, LOWER(sheet_number))` UNIQUE on `drawings`
- `(file_sha256, project_id)` on `drawing_revisions` (dedup lookup)
- `(drawing_revision_id)` on `markups`
- `(actor_user_id, created_at)` on `audit_logs`
- GIN index on `drawings.title` and `markups.note_text` for full-text search

---

## 6. Cross-Cutting Concerns

### 6.1 Full-Text Search

- `GET /search?q=&project_id=` spans project names, drawing titles, and markup notes
- PostgreSQL `tsvector` GIN indexes; ranked results with `ts_rank`
- Viewer results filtered by `project_assignments`

### 6.2 Rate Limiting

- Per-user rolling 60-second counter stored in-memory (Caffeine cache)
- Cap 120; exceeds return 429 with `Retry-After`
- Counter incremented only after successful auth so unauthenticated floods don't exhaust a user's quota

### 6.3 Observability

- SLF4J + Logback JSON: `request_id`, `user_id`, `method`, `path`, `status`, `duration_ms`
- `/actuator/health` — DB + filesystem writability
- `/actuator/metrics` — request counters, rate-limit rejections, import counts

### 6.4 Offline Guarantee

- No outbound HTTP calls; all frontend assets served by Spring Boot
- No CDN references in Angular build; custom webpack config strips external fonts
- All third-party JARs bundled in the executable JAR via `spring-boot-maven-plugin`

---

## 7. Error Envelope

All errors share a common JSON shape:
```json
{ "error": "<code>", "message": "<human>", "details": { ... } }
```

| HTTP | Code examples |
|------|---------------|
| 400 | `validation_failed`, `invalid_format`, `zoom_out_of_range` |
| 401 | `unauthenticated`, `session_expired` |
| 403 | `forbidden` |
| 404 | `not_found` (also used for Viewer-scope enumeration defense) |
| 409 | `duplicate_revision`, `revision_limit_exceeded`, `user_limit_exceeded` |
| 423 | `account_locked` |
| 429 | `rate_limited` |
| 500 | `internal_error` |

---

## 8. Deployment

- **Single executable JAR** — `java -jar viewer.jar` binds `localhost:8080`
- Angular build output packaged under `src/main/resources/static/` at Maven build time
- Config via `application.yml` + environment variables: `DB_URL`, `FILE_STORAGE_ROOT`, `BACKUP_DIR`, `SESSION_SIGNING_KEY`
- Flyway migrations applied at boot
- Scheduled tasks via Spring `@Scheduled` — retention, reaper, backup
- No Docker, no external services; PostgreSQL runs as a local OS process or embedded container

---

## 9. Testing Protocol (`run_tests.sh`)

Testing must validate **actual functionality**, not just check boxes.

- **Docker Mandatory:** `run_tests.sh` executes all tests entirely within Docker. The script builds the Spring Boot API image, the Angular image, and a PostgreSQL test container via `docker compose`, applies Flyway migrations, runs the suites, and tears the stack down. No reliance on host-installed JDK, Node, or PostgreSQL.
- **Native Languages:** Tests are written in the project's primary languages — backend in **Java (JUnit 5 + Mockito + RestAssured)**, frontend in **TypeScript (Karma + Jasmine)**. No test suites in Bash.
- **Deep Validation:** API tests call the **actual HTTP endpoints** on the running JAR container and assert on full JSON payload shape — no regex or substring checks. Coverage target is **≥ 90%** for all suites, measured via JaCoCo (backend) and Karma coverage (frontend).
- **Comprehensive Coverage:** Includes full frontend component tests, backend unit tests, and E2E (API) tests. This is a **fullstack** project, so the `API_tests` folder is retained.

### 9.1 Backend unit tests (JUnit 5 + Mockito) — ≥ 90% line coverage via JaCoCo
- Import pipeline: format validation, SHA-256 dedup within project scope, sheet-number identity parsing, revision numbering, 10-cap eviction order
- DXF layer extraction and `$INSUNITS` mapping to `native_unit`
- Viewer-state clamping (zoom [10, 2000], rotation ∈ {0, 90, 180, 270})
- Measurement math: feet-and-inches rounding to 1/16", metric mm, `BigDecimal` determinism
- Markup geometry validation: pin note ≤ 500 chars, sketch ≤ 2000 points, color constraints per type
- Retention job: preserve 2 most recent active + all pinned, soft-delete rest older than threshold
- Audit ring buffer: 10,001st insert evicts oldest (trigger test)
- BCrypt verify + lockout math (5 in 30 min), session idle expiry (60 min)
- Rate limiter: 120 req / 60s rolling, per-user isolation

### 9.2 Frontend component tests (Karma + Jasmine) — ≥ 90% line coverage
- Canvas renderer: pan/zoom transforms, rotation, fit-to-screen
- Layer panel: toggle emits correct `hiddenLayers` payload
- Measurement tool: click-click interaction surfaces returned distance
- Markup toolbar: type selection, color picker constraints, pin note length guard
- Revision slider & compare view: correct revision selection, split-pane render
- Login form: lockout banner renders on 423, 429 shows `Retry-After`

### 9.3 API / E2E tests (JUnit 5 + RestAssured against the running JAR container) — ≥ 90% line coverage
Tests hit real HTTP endpoints inside the Docker network and validate the full JSON payload shape — not just status codes.
- Auth: login → session cookie → logout; 5 bad attempts → `account_locked`; 61st req in 60s → 429
- Project assignment: Viewer GET for unassigned project → 404 (not 403)
- Batch import of 200 files: mixed `ACCEPTED` / `DUPLICATE_REVISION` / `INVALID_FORMAT` results, batch commits only successes
- Revision: 11th revision import soft-deletes oldest non-pinned
- Compare: two active revisions → metadata + URLs; soft-deleted revision → 404
- Markup CRUD: create / edit / delete each emits correct audit row; PNG export returns `image/png`
- Retention: scheduled run respects per-project threshold and preserves pinned + 2 most recent
- Admin: audit log filters by `actor_user_id`, `project_id`, date range; export masks password hashes
- Backup: scheduled backup writes a file in configured dir; path traversal attempt rejected
- Restore: CLI flag replays into fresh DB, writes `BACKUP_RESTORED` audit row on next boot
