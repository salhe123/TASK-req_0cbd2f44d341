# Follow-Up Review of Previously Reported Issues
Date: 2026-04-21

## Scope and Boundary
- Reviewed previously reported issues from `static_delivery_acceptance_architecture_audit_2026-04-21_codex.md`
- Static analysis only
- Did not start the project, run tests, run Docker, or perform browser/manual checks
- Conclusions are limited to what is provable from current repository contents

## Summary
- Fixed: 6
- Partially Fixed: 0
- Not Fixed: 0

## Issue-by-Issue Verification

### 1. Compare mode does not render two revisions side-by-side as drawings
- Status: Fixed
- Rationale: Compare UI now loads and renders actual drawing SVG content for both left and right revisions (not just thumbnails/metadata), with dedicated drawing panes and compare controls.
- Evidence:
  - `frontend/src/app/views/revision-compare/revision-compare.component.ts:42`
  - `frontend/src/app/views/revision-compare/revision-compare.component.ts:49`
  - `frontend/src/app/views/revision-compare/revision-compare.component.ts:163`
  - `frontend/src/app/services/drawing.service.ts:61`

### 2. Restore CLI exits with status 0 even when restore fails
- Status: Fixed
- Rationale: Restore flow now tracks `exitCode`, sets non-zero on failure, persists `FAILED` restore event best-effort, and exits with `System.exit(exitCode)`.
- Evidence:
  - `backend/src/main/java/com/viewer/backup/RestoreRunner.java:65`
  - `backend/src/main/java/com/viewer/backup/RestoreRunner.java:74`
  - `backend/src/main/java/com/viewer/backup/RestoreRunner.java:82`
  - `backend/src/main/java/com/viewer/backup/RestoreRunner.java:89`

### 3. Revision cap enforcement applies only to active/pinned revisions, not total stored revisions
- Status: Fixed
- Rationale: Import pipeline now enforces cap using all stored revisions (`findByDrawingIdOrderByRevisionNumberAsc`), evicts one non-pinned row when at cap, and hard-deletes row/files to keep total retained rows bounded.
- Evidence:
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:103`
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:110`
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:112`
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:127`

### 4. Session signing key is documented/configured as token HMAC key but unused
- Status: Fixed
- Rationale: Configuration/docs were aligned to the implemented opaque DB-backed session model: signing-key config entry removed, `AuthProperties.Session` now contains only idle timeout, and README no longer documents `SESSION_SIGNING_KEY`.
- Evidence:
  - `backend/src/main/resources/application.yml:35`
  - `backend/src/main/java/com/viewer/config/AuthProperties.java:21`
  - `README.md:103`
  - `backend/src/main/java/com/viewer/auth/SessionService.java:49`

### 5. Compare mode is not discoverable from main viewer workflow
- Status: Fixed
- Rationale: Drawing viewer now includes explicit compare controls (left/right revision selectors and “Compare revisions” button) and navigates to compare route with selected revision query params.
- Evidence:
  - `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:70`
  - `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:84`
  - `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:408`
  - `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:412`

### 6. Default admin credentials remain active if env vars are omitted
- Status: Fixed
- Rationale: Bootstrap now refuses startup without explicit `ADMIN_PASSWORD` unless operator explicitly opts in via `VIEWER_ALLOW_DEFAULT_ADMIN=true`; default admin credentials are no longer unconditional.
- Evidence:
  - `backend/src/main/java/com/viewer/config/DataInitializer.java:34`
  - `backend/src/main/java/com/viewer/config/DataInitializer.java:39`
  - `backend/src/main/java/com/viewer/config/DataInitializer.java:40`
  - `backend/src/main/java/com/viewer/config/DataInitializer.java:45`

## Final Assessment
All previously reported issues in the referenced audit are fixed in the current repository state based on static code evidence, and each fix addresses the original root cause rather than only a surface symptom.
Static boundary still applies:
- This recheck did not execute the project or tests
- Runtime integration behavior remains manual verification scope in general
