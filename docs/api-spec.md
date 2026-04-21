# Construction Drawing Viewer & Markup Management System — API Specification

Base URL: `/api` (served by the Spring Boot JAR on `localhost:8080`).
Authenticated endpoints require an HTTP-only session cookie issued at login.
State-changing requests from the SPA include a CSRF double-submit header `X-CSRF-Token: <value>`.
Every authenticated request is counted against a per-user rolling rate limit of **120 req / 60 s**; beyond → 429 `rate_limited` with `Retry-After`.
Sessions expire after **60 minutes** of inactivity.
List endpoints support `page` and `size` query parameters.

---

## 1. Authentication & Session (`/api/auth`)

### POST `/login`
Request:
```json
{ "username": "viewer1", "password": "plaintext" }
```
Response:
```json
{
  "userId": "uuid",
  "username": "viewer1",
  "role": "VIEWER",
  "sessionExpiresAt": "04/20/2026 08:42 PM"
}
```
Sets `Set-Cookie: SESSION=<opaque>; HttpOnly; SameSite=Strict`.
Errors:
- 401 `unauthenticated` — invalid credentials
- 423 `account_locked` — 5 failed attempts within 30 minutes; includes `lockedUntil`

### POST `/logout`
Invalidates the current session and writes `USER_LOGOUT` audit row.

### GET `/session`
Returns current session metadata including `lastActivityAt`, `sessionExpiresAt`, and `role`.

### POST `/change-password`
```json
{ "oldPassword": "...", "newPassword": "..." }
```
Errors:
- 400 `validation_failed` — password policy not met

---

## 2. Projects (`/api/projects`)

### GET `/`
Viewer scope: only assigned projects.
Admin scope: all projects.
Filters: `keyword`.
Response item:
```json
{
  "id": "uuid",
  "name": "Riverside Tower",
  "description": "12-story mixed use",
  "defaultUnit": "FEET_INCHES",
  "retentionDays": 365,
  "drawingCount": 184,
  "createdAt": "03/01/2026 09:12 AM"
}
```

### POST `/`  *(Administrator)*
```json
{
  "name": "Riverside Tower",
  "description": "12-story mixed use",
  "defaultUnit": "FEET_INCHES",
  "retentionDays": 365
}
```
Writes `PROJECT_CREATED`.

### GET `/{projectId}`

### PUT `/{projectId}`  *(Administrator)*

### DELETE `/{projectId}`  *(Administrator)*
Cascades revision soft-delete; filesystem reaper hard-deletes 30 days later.
Writes `PROJECT_DELETED`.

### GET `/{projectId}/assignments`  *(Administrator)*
Lists assigned Viewers.

### POST `/{projectId}/assignments`  *(Administrator)*
```json
{ "userId": "uuid" }
```
Writes `ASSIGNMENT_CHANGED`.

### DELETE `/{projectId}/assignments/{userId}`  *(Administrator)*

### GET `/{projectId}/sheet-index`  *(Viewer, Administrator)*
Returns the drawing list with auto-generated thumbnails.
```json
[
  {
    "drawingId": "uuid",
    "sheetNumber": "A-101",
    "title": "First Floor Plan",
    "discipline": "ARCHITECTURAL",
    "sheetSize": "A1",
    "currentRevisionNumber": 4,
    "thumbnailUrl": "/api/drawings/uuid/revisions/uuid/thumbnail.png"
  }
]
```

---

## 3. Drawing Import (`/api/projects/{projectId}/drawings`)  *(addresses Q1)*

### POST `/:batch-import`  *(Administrator)*
`multipart/form-data` — up to **200 files** per request. Each file is DXF or SVG.

Per-file response:
```json
{
  "results": [
    {
      "filename": "A-101.dxf",
      "status": "ACCEPTED",
      "drawingId": "uuid",
      "revisionId": "uuid",
      "revisionNumber": 1,
      "sheetNumber": "A-101",
      "sha256": "abc123..."
    },
    {
      "filename": "A-102.dxf",
      "status": "DUPLICATE_REVISION",
      "drawingId": "uuid",
      "existingRevisionNumber": 3
    },
    {
      "filename": "broken.svg",
      "status": "INVALID_FORMAT",
      "error": "Missing <svg> root"
    },
    {
      "filename": "A-103.dxf",
      "status": "REVISION_LIMIT_EXCEEDED",
      "drawingId": "uuid"
    }
  ],
  "acceptedCount": 1,
  "rejectedCount": 3
}
```

Per-file statuses:
- `ACCEPTED` — new drawing or new revision
- `DUPLICATE_REVISION` — SHA-256 matches existing revision of same sheet
- `INVALID_FORMAT` — format validation failed
- `REVISION_LIMIT_EXCEEDED` — 10 pinned revisions already exist

Writes one `FILE_IMPORTED` audit row per success.

### GET `/`  *(Viewer, Administrator)*
List drawings in a project. Filters: `discipline`, `sheetSize`, `keyword`, `uploadedFrom`, `uploadedTo`.

### GET `/{drawingId}`
Drawing metadata + revision list summary.
```json
{
  "id": "uuid",
  "projectId": "uuid",
  "sheetNumber": "A-101",
  "title": "First Floor Plan",
  "discipline": "ARCHITECTURAL",
  "sheetSize": "A1",
  "nativeUnit": "FEET_INCHES",
  "revisions": [
    { "id": "uuid", "revisionNumber": 1, "uploadedAt": "03/14/2026", "status": "ACTIVE" }
  ]
}
```

### DELETE `/{drawingId}`  *(Administrator)*

---

## 4. Revisions (`/api/drawings/{drawingId}/revisions`)  *(addresses Q4)*

### GET `/`
Lists revisions for the slider; Viewer sees only `ACTIVE` + `PINNED`.

### GET `/{revisionId}`
Returns revision metadata plus presigned-style `fileUrl` (same-origin) and `thumbnailUrl`.

### GET `/{revisionId}/file`
Streams the raw DXF or SVG bytes. Content-Type `image/vnd.dxf` or `image/svg+xml`. Writes `DRAWING_OPENED` audit row.

### POST `/{revisionId}:pin`  *(Administrator)*
Marks revision as `PINNED` (never auto-soft-deleted).

### POST `/{revisionId}:unpin`  *(Administrator)*

### POST `/{revisionId}:soft-delete`  *(Administrator)*

### GET `/compare`
Query params: `left=<revisionId>&right=<revisionId>`.
Both revisions must belong to the drawing and be visible to the caller.
```json
{
  "drawingId": "uuid",
  "left":  { "id": "uuid", "revisionNumber": 3, "uploadedAt": "03/14/2026", "fileUrl": "/api/..." },
  "right": { "id": "uuid", "revisionNumber": 4, "uploadedAt": "04/02/2026", "fileUrl": "/api/..." }
}
```
Writes `REVISION_COMPARED`.

Errors:
- 404 `not_found` — caller lacks project assignment or revision is `SOFT_DELETED` (for Viewers)

---

## 5. Viewer State & Measurement (`/api/drawings/{drawingId}`)  *(addresses Q2)*

### GET `/viewer-state`
Returns the caller's last viewer state for this drawing. Empty object if none.
```json
{
  "zoomPercent": 125,
  "panX": -320,
  "panY": 104,
  "rotationDegrees": 0,
  "hiddenLayers": ["GRID", "NOTES"],
  "snapEnabled": true,
  "updatedAt": "04/20/2026 06:31 PM"
}
```

### PUT `/viewer-state`
Debounced client-side to 1 Hz.
```json
{
  "zoomPercent": 200,
  "panX": -320,
  "panY": 104,
  "rotationDegrees": 90,
  "hiddenLayers": ["GRID"],
  "snapEnabled": false
}
```
Errors:
- 400 `zoom_out_of_range` — not in `[10, 2000]`
- 400 `invalid_rotation` — not in `{0, 90, 180, 270}`

### GET `/revisions/{revisionId}/layers`
Returns DXF layer definitions extracted at import.
```json
[
  { "name": "WALLS",   "colorRgb": "#000000", "defaultVisible": true  },
  { "name": "GRID",    "colorRgb": "#808080", "defaultVisible": false },
  { "name": "DOORS",   "colorRgb": "#1E90FF", "defaultVisible": true  }
]
```

### POST `/revisions/{revisionId}/measure`
Click-two-points distance.
```json
{ "pointA": { "x": 120.5, "y": 340.0 }, "pointB": { "x": 420.5, "y": 340.0 } }
```
Response:
```json
{ "distanceValue": "25' 0\"", "unit": "FEET_INCHES", "raw": "7620.00", "rawUnit": "MILLIMETERS" }
```
If the drawing's `nativeUnit = UNITLESS`, server falls back to the project's `defaultUnit`.

---

## 6. Markups (`/api/revisions/{revisionId}/markups`)  *(addresses Q3)*

### GET `/`
Lists all non-deleted markups for the revision.

### POST `/`
```json
{
  "type": "PIN",
  "geometry": { "x": 412.1, "y": 208.7 },
  "noteText": "Check HVAC routing clearance",
  "color": "RED"
}
```
or
```json
{
  "type": "SKETCH",
  "geometry": { "strokeWidth": 2, "points": [ { "x": 10, "y": 20 }, { "x": 15, "y": 25 } ] },
  "color": "BLUE"
}
```
or
```json
{
  "type": "HIGHLIGHT_RECT",
  "geometry": { "x": 100, "y": 100, "width": 80, "height": 40 },
  "color": "GREEN"
}
```
Validation rules:
- `PIN.noteText` ≤ 500 chars; color locked to `RED`
- `SKETCH.points` ≤ 2000 entries
- color ∈ `{RED, BLUE, GREEN, BLACK}`

Writes `MARKUP_ADDED` audit row with geometry hash.

Errors:
- 400 `validation_failed` — note > 500 chars, points > 2000, disallowed color

### PUT `/{markupId}`
Partial update of geometry / note / color. Writes `MARKUP_EDITED`.

### DELETE `/{markupId}`
Soft-delete (sets `deleted_at`). Writes `MARKUP_DELETED`.

### POST `/:copy-to-revision`
Carry a set of markups from this revision to another revision of the **same drawing**.
```json
{ "targetRevisionId": "uuid", "markupIds": ["uuid", "uuid"] }
```
Response: created markup ids with `copiedFromMarkupId` field.

### POST `/:export-png`
Server-rendered composite.
```json
{
  "visibleLayers": ["WALLS", "DOORS"],
  "includeMarkups": true,
  "zoomPercent": 100,
  "rotationDegrees": 0
}
```
Returns `image/png` stream. Writes `MARKUP_EXPORTED`.

---

## 7. Search (`/api/search`)

### GET `/`
Query params: `q` (required), `projectId` (optional — required for Viewers), `scope` (`projects|drawings|markups|all`, default `all`).
Response:
```json
{
  "projects":  [ { "id": "uuid", "name": "Riverside Tower" } ],
  "drawings":  [ { "id": "uuid", "sheetNumber": "A-101", "title": "First Floor Plan" } ],
  "markups":   [ { "id": "uuid", "drawingRevisionId": "uuid", "noteText": "Check HVAC routing clearance" } ]
}
```
Viewer results are filtered by `project_assignments`; unassigned projects are never returned.

---

## 8. Administration (`/api/admin`)

### Users — `/admin/users`

#### POST `/`
```json
{ "username": "viewer2", "password": "initial-password", "role": "VIEWER" }
```
Errors:
- 409 `user_limit_exceeded` — 50 active accounts already exist

#### GET `/`
Filters: `role`, `status`, `keyword`. Password hashes never returned.

#### PUT `/{id}`

#### PUT `/{id}/unlock`
Clears lockout state.

#### POST `/{id}/reset-password`

#### DELETE `/{id}`
Revokes all sessions for the user.

### Audit Logs — `/admin/audit`

#### GET `/logs`
Append-only — no mutation endpoints.
Filters: `actorUserId`, `projectId`, `action`, `dateFrom`, `dateTo`.
Pagination via `page` / `size`.

Covered actions:
`USER_LOGIN`, `USER_LOGOUT`, `USER_LOGIN_FAILED`, `USER_LOCKED`,
`DRAWING_OPENED`, `FILE_IMPORTED`,
`MARKUP_ADDED`, `MARKUP_EDITED`, `MARKUP_DELETED`, `MARKUP_EXPORTED`,
`REVISION_COMPARED`,
`PROJECT_CREATED`, `PROJECT_DELETED`, `ASSIGNMENT_CHANGED`,
`RETENTION_APPLIED`,
`BACKUP_CREATED`, `BACKUP_RESTORED`.

Response item:
```json
{
  "id": "uuid",
  "actorUserId": "uuid",
  "action": "MARKUP_ADDED",
  "resourceType": "markup",
  "resourceId": "uuid",
  "sourceIp": "10.0.0.12",
  "before": null,
  "after": { "type": "PIN", "geometryHash": "sha256:..." },
  "createdAt": "04/20/2026 06:31 PM"
}
```

#### GET `/logs:export`
Streams a CSV export. Password hashes and session tokens are masked to `***MASKED***`.

### Retention Policy — `/admin/projects/{projectId}/retention`

#### PUT `/`
```json
{ "retentionDays": 365, "enabled": true }
```
Range: 30–3650 days. `enabled=false` disables retention for the project.

### Backups — `/admin/backups`

#### GET `/`
Lists timestamped `pg_dump` archives with size and created-at.
```json
[
  { "id": "uuid", "filePath": "/backups/backup_20260419_010000.dump", "sizeBytes": 128394213, "createdAt": "04/19/2026 01:00 AM" }
]
```

#### POST `/run-now`  *(Administrator)*
Triggers an ad-hoc backup. Writes `BACKUP_CREATED`.

> **Restore** is an offline CLI operation — the JAR must be stopped.
> `java -jar viewer.jar --restore=<file> --restored-by=<username>`
> On next boot the service writes a `BACKUP_RESTORED` audit row.

---

## 9. Health & Diagnostics

### GET `/actuator/health`
`200 { "status": "UP" }`.

### GET `/actuator/health/readiness`
Checks DB connectivity, Flyway migrations applied, and filesystem writability.

### GET `/actuator/metrics`
```json
{
  "requestsTotal": 18423,
  "errorsTotal": 12,
  "rateLimitRejectionsTotal": 3,
  "activeSessions": 17,
  "importsTotal": 842,
  "auditRingDepth": 9987
}
```

---

## 10. Conventions

- **CSRF:** state-changing SPA requests include `X-CSRF-Token`; missing/invalid → 403 `forbidden`.
- **RBAC scoping:** Viewers get 404 (not 403) on any resource outside their `project_assignments` to prevent enumeration.
- **Idle expiry:** any request where `now() - lastActivityAt > 60 min` → 401 `session_expired`.
- **Rate limit:** 120 req / 60 s per authenticated user → 429 `rate_limited` with `Retry-After`.
- **Timestamps:** response dates render **MM/DD/YYYY** and times 12-hour AM/PM; stored internally as UTC `TIMESTAMPTZ`.
- **Numeric values:** dimensions and `BigDecimal` quantities serialized as strings to avoid float drift.
- **Errors:** always envelope `{ "error": "<code>", "message": "...", "details": { ... } }`.

| HTTP | Common codes |
|------|--------------|
| 400 | `validation_failed`, `invalid_format`, `zoom_out_of_range`, `invalid_rotation` |
| 401 | `unauthenticated`, `session_expired` |
| 403 | `forbidden` |
| 404 | `not_found` |
| 409 | `duplicate_revision`, `revision_limit_exceeded`, `user_limit_exceeded` |
| 423 | `account_locked` |
| 429 | `rate_limited` |
| 500 | `internal_error` |
