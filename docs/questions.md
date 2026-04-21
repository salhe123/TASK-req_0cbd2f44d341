## Business Logic Questions Log

### 1. How does batch DXF/SVG import and SHA-256 deduplication work?
- **Problem:** Prompt requires batch import of up to 200 files with SHA-256 idempotency and auto-incremented revision numbers, but doesn't define duplicate scope or how new drawings vs new revisions are distinguished.
- **My Understanding:** Duplicates are scoped per-drawing within a project; drawing identity comes from the sheet number; batch is per-file atomic.
- **Solution:** Hash each file with SHA-256 and match against `drawing_revisions.file_sha256` scoped to `project_id`. Drawing identity is the parsed `sheet_number` (DXF `$SHEETNAME`, SVG `<title>`, or filename stem). If sheet is new → create drawing with `revision_number=1`; if hash matches existing revision → reject as `DUPLICATE_REVISION`; if sheet exists with new hash → insert revision `max+1`, capped at 10. Batch returns per-file status array; failures don't abort siblings. One `FILE_IMPORTED` audit per success.

---

### 2. How is viewer state (zoom, pan, layers, rotation, measurement) managed?
- **Problem:** Prompt defines zoom 10–2000%, DXF layer toggles, 90° rotation, and two-point measurement in feet/inches or metric — but doesn't say how state persists or how measurement resolves when no scale is embedded.
- **My Understanding:** State is per-user per-drawing; DXF layers are extracted at import; measurement falls back to a project-level default unit.
- **Solution:** On import, parse DXF `LAYER` table into `drawing_layers` and `$INSUNITS` into `drawings.native_unit`. Persist viewer state in `viewer_states(user_id, drawing_id, zoom_percent, pan_x, pan_y, rotation_degrees, hidden_layers[], snap_enabled)`, debounced 1/sec. Server clamps zoom to [10, 2000] and rotation to {0, 90, 180, 270}. Measurement endpoint takes two points + revision id, returns `{distance, unit}` using `Decimal` math; fallback unit is project-level. Snap-to-grid is client-only.

---

### 3. How do markup annotations persist and export?
- **Problem:** Prompt allows pins (notes ≤500 chars), freehand sketches, highlight rectangles, group toggle, and PNG export — but doesn't say if markups are tied to a revision or how PNG is composited.
- **My Understanding:** Markups are bound to a specific revision; PNG export is server-rendered honoring caller's visibility state.
- **Solution:** `markups(id, drawing_revision_id, author_user_id, type, geometry_json, note_text, color, created_at, deleted_at)`. Types: `PIN {x,y}`, `SKETCH {width, points[]}` (max 2000 pts), `HIGHLIGHT_RECT {x,y,w,h}`. Note text ≤500 chars, pin color locked to red. Markups don't auto-carry to new revisions; explicit `POST /markups:copy-to-revision` duplicates them. PNG export rasterizes server-side with `{revision_id, visible_layers[], include_markups, zoom, rotation}`, z-order highlight < sketch < pin. Audit every create/edit/delete/export.

---

### 4. How do the 10-revision cap, comparison, and retention policy coexist?
- **Problem:** Prompt allows up to 10 revisions, split-pane comparison, and retention that soft-deletes revisions >365 days while preserving the 2 most recent — but doesn't define how these rules compose.
- **My Understanding:** The 10-cap evicts oldest non-pinned on import; retention runs nightly; soft-deleted revisions are hidden from the slider but remain in audit.
- **Solution:** `drawing_revisions.status ∈ {ACTIVE, SOFT_DELETED, PINNED}`. Slider and compare show only `ACTIVE` + `PINNED`. On import, if 10 non-soft-deleted revisions exist, oldest non-pinned is soft-deleted first. Nightly 02:00 retention job soft-deletes revisions older than the per-project threshold (default 365d) except the 2 most recent active and all pinned. Compare endpoint `GET /drawings/{id}/compare?left=&right=` returns both revisions' metadata and URLs; split-pane renders client-side. Files are reaped 30d after soft-delete if no references remain.

---

### 5. How do RBAC, sessions, rate limiting, audit, and backup interact?
- **Problem:** Prompt defines Admin/Viewer roles, BCrypt + 5-attempt lockout for 30min, 60min idle expiry, 10,000-entry audit log, 120 req/min rate limit, and scheduled pg_dump — but doesn't define audit eviction, rate-limit window, or restore flow.
- **My Understanding:** Viewers are scoped to assigned projects; audit is FIFO-evicted on insert; rate limits use a rolling 60s window; restore is an offline JAR operation.
- **Solution:** Two roles: `ADMIN` (full) and `VIEWER` (read + markup on assigned projects). Every query for Viewers joins `project_assignments`; unauthorized id lookups return 404, not 403. User cap 50. BCrypt cost 12; 5 failed attempts in 30min sets `locked_until = now()+30min`. Sessions are opaque-token cookies; `last_activity_at` updated on every request; >60min idle → `SESSION_EXPIRED`. Rate limit: per-user rolling 60s counter capped at 120, counted only after auth. Audit has a strict 10,000-row cap enforced by a `BEFORE INSERT` trigger that FIFO-evicts the oldest; exports mask password hashes. Backups are scheduled `pg_dump` to a validated directory; restore runs via `--restore=<file> --restored-by=<user>` CLI flag on a stopped JAR and writes a `BACKUP_RESTORED` audit row on next boot.
