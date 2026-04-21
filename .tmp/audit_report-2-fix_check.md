# Follow-Up Review of Previously Reported Issues
Date: 2026-04-21

## Scope and Boundary
- Reviewed previously reported issues from `.tmp/delivery-acceptance-architecture-audit-2026-04-21-codex.md`
- Static analysis only
- Did not start the project, run tests, run Docker, or perform browser/manual checks
- Conclusions are limited to what is provable from current repository contents

## Summary
- Fixed: 2
- Partially Fixed: 1
- Not Fixed: 2

## Issue-by-Issue Verification

### 1. Measurement is not derived from embedded drawing scale metadata
- Status: Fixed
- Rationale: DXF scale metadata extraction is now implemented and wired into import persistence, and measurement still consumes persisted `scaleFactor`, addressing the prior root cause.
- Evidence:
  - `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:101`
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:102`
  - `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:106`
  - `backend/src/main/java/com/viewer/viewer/ViewerStateService.java:146`
  - `backend/src/test/java/com/viewer/drawings/parse/DxfScannerTest.java:39`

### 2. Deployment documentation is internally contradictory for static verification
- Status: Partially Fixed
- Rationale: README now introduces an authoritative default/opt-in deployment model, but internal defaults remain inconsistent in docs (e.g., env table defaults still imply external DB defaults), so ambiguity is reduced but not fully eliminated.
- Evidence:
  - `README.md:158`
  - `README.md:159`
  - `README.md:109`
  - `README.md:116`
  - `backend/src/main/java/com/viewer/ViewerApplication.java:30`
  - `backend/src/main/java/com/viewer/ViewerApplication.java:51`

### 3. Admin/viewer landing experiences are mostly merged into one route/component
- Status: Fixed
- Rationale: Role-based landing now redirects admins to a dedicated `/admin` dashboard route/component, separating initial admin and viewer experiences at route level.
- Evidence:
  - `frontend/src/app/app-routes.ts:39`
  - `frontend/src/app/app-routes.ts:56`
  - `frontend/src/app/views/admin-dashboard/admin-dashboard.component.ts:9`
  - `frontend/src/app/views/admin-dashboard/admin-dashboard.component.ts:14`

### 4. Security integration coverage gap for cross-project object-level access on some endpoints
- Status: Not Fixed
- Rationale: Markup and viewer-state API tests still primarily exercise admin happy-path/validation/authentication, and do not show explicit viewer cross-project denial coverage for these endpoints. Added invariant tests cover soft-delete visibility behavior, but not the specific cross-project object-level gap previously reported.
- Evidence:
  - `API_tests/src/test/java/com/viewer/api/MarkupsApiTest.java:205`
  - `API_tests/src/test/java/com/viewer/api/MarkupsApiTest.java:24`
  - `API_tests/src/test/java/com/viewer/api/ViewerStateApiTest.java:27`
  - `API_tests/src/test/java/com/viewer/api/ViewerStateApiTest.java:165`
  - `API_tests/src/test/java/com/viewer/api/FullInvariantApiTest.java:82`

### 5. Built artifacts are committed in repository tree (`backend/target/**`)
- Status: Not Fixed
- Rationale: Generated build output under `backend/target/**` remains present in current repository contents.
- Evidence:
  - `backend/target/classes/application.yml:1`
  - `backend/target/classes/db/migration/V1__initial_schema.sql:1`

## Final Assessment
The follow-up recheck shows meaningful progress on core functional and UX-rooted findings (measurement metadata handling and role-based landing separation), with documentation consistency improved but still not fully resolved, while the previously identified security test-coverage gap and committed build-artifact issue remain open. Static boundary still applies:
- This recheck did not execute the project or tests
- Runtime integration behavior remains manual verification scope in general
