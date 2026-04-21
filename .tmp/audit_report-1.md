# Static Delivery Acceptance & Project Architecture Audit
Date: 2026-04-21
Scope: Static-only review (no runtime execution)

## 1. Verdict
- Overall conclusion: **Partial Pass**

## 2. Scope and Static Verification Boundary
- Reviewed:
  - Documentation, config, packaging, and startup/test instructions (`README.md`, `run_tests.sh`, `docker-compose.yml`, Maven/Angular configs).
  - Backend security/authn/authz/session/rate-limit code and API controllers/services.
  - Data model and Flyway migrations.
  - Frontend role flows, viewer, compare, search, admin views.
  - Backend unit/webslice tests, API integration tests, frontend tests (static inspection only).
- Not reviewed:
  - Real runtime behavior, browser rendering quality/performance, actual backup/restore execution outcome, true offline deployment on target hardware.
- Intentionally not executed:
  - Project startup, tests, Docker, DB, browser, any external services.
- Manual verification required for claims involving:
  - End-to-end runtime stability/performance under large drawings and 200-file imports.
  - Real backup/restore drill behavior and operator UX.
  - Actual visual/interaction polish on device classes.

## 3. Repository / Requirement Mapping Summary
- Prompt core goal mapped: offline construction drawing system with project-scoped RBAC, DXF/SVG import, revisioning, markup workflows, auditing, search, and local backup.
- Main mapped implementation areas:
  - Auth/session/RBAC/rate limit: `backend/src/main/java/com/viewer/config/SecurityConfig.java`, `backend/src/main/java/com/viewer/auth/*`, `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java`.
  - Drawing/revision/markup/search/audit/backup: `backend/src/main/java/com/viewer/{drawings,revisions,markups,search,audit,backup}/*`.
  - Data constraints/indexes/retention trigger: `backend/src/main/resources/db/migration/V1__initial_schema.sql`, `V2__audit_trigger.sql`, `V3__*.sql`, `V4__*.sql`.
  - Frontend role-specific flows and viewer UX: `frontend/src/app/views/*`, `frontend/src/app/canvas/*`.
  - Test coverage assets: backend tests, API tests, frontend tests.

## 4. Section-by-section Review

### 1.1 Documentation and static verifiability
- Conclusion: **Pass**
- Rationale: Startup/config/test instructions are present and map to actual files and build tooling.
- Evidence: `README.md:20`, `README.md:91`, `README.md:128`, `backend/pom.xml:187`, `run_tests.sh:1`, `docker-compose.yml:1`
- Manual verification note: Runtime claims still require manual execution.

### 1.2 Material deviation from Prompt
- Conclusion: **Partial Pass**
- Rationale: Core domain fit exists, but major compare-mode behavior is reduced to metadata + thumbnails instead of true side-by-side drawing rendering; revision storage cap semantics diverge.
- Evidence: `frontend/src/app/views/revision-compare/revision-compare.component.ts:17`, `frontend/src/app/views/revision-compare/revision-compare.component.ts:27`, `backend/src/main/java/com/viewer/revisions/dto/CompareResponse.java:6`, `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:103`

### 2.1 Core requirements coverage
- Conclusion: **Partial Pass**
- Rationale: Many explicit requirements are implemented (RBAC, lockout, rate limit, imports, markups, audit, search), but some core prompt behaviors are incomplete/misaligned (compare rendering, strict revision storage cap).
- Evidence: `backend/src/main/java/com/viewer/config/RateLimitFilter.java:44`, `backend/src/main/java/com/viewer/auth/AuthService.java:87`, `backend/src/main/java/com/viewer/drawings/DrawingImportService.java:21`, `backend/src/main/java/com/viewer/audit/AuditAdminController.java:30`, `frontend/src/app/views/revision-compare/revision-compare.component.ts:14`, `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:103`

### 2.2 End-to-end deliverable vs demo/fragment
- Conclusion: **Pass**
- Rationale: Repo has complete backend/frontend/test structure, migrations, packaging, and extensive test suites; not a single-file demo.
- Evidence: `backend/src/main/java/com/viewer/ViewerApplication.java:15`, `frontend/src/app/app.module.ts:1`, `API_tests/src/test/java/com/viewer/api/FullstackJourneyE2ETest.java:18`, `README.md:31`

### 3.1 Engineering structure and decomposition
- Conclusion: **Pass**
- Rationale: Modules are clearly separated by responsibility; cross-cutting concerns (security, errors, audits) are centralized.
- Evidence: `backend/src/main/java/com/viewer/config/SecurityConfig.java:17`, `backend/src/main/java/com/viewer/common/GlobalExceptionHandler.java:17`, `backend/src/main/java/com/viewer/projects/ProjectService.java:29`, `frontend/src/app/services/revisions.service.ts:25`

### 3.2 Maintainability/extensibility
- Conclusion: **Partial Pass**
- Rationale: Generally maintainable, but notable contract/config drift exists (`SESSION_SIGNING_KEY` documented as HMAC signing key but unused in implementation).
- Evidence: `README.md:112`, `backend/src/main/resources/application.yml:35`, `backend/src/main/java/com/viewer/config/AuthProperties.java:24`, `backend/src/main/java/com/viewer/auth/SessionService.java:45`

### 4.1 Engineering details/professionalism (errors, logging, validation, API)
- Conclusion: **Partial Pass**
- Rationale: Strong validation/error shaping is present, but restore flow exits with success code even on failure, weakening operational reliability for recovery drills.
- Evidence: `backend/src/main/java/com/viewer/common/GlobalExceptionHandler.java:20`, `backend/src/main/java/com/viewer/markups/MarkupValidator.java:21`, `backend/src/main/java/com/viewer/backup/RestoreRunner.java:71`, `backend/src/main/java/com/viewer/backup/RestoreRunner.java:75`

### 4.2 Product-level organization vs example
- Conclusion: **Pass**
- Rationale: Application resembles product code (migrations, roles, scheduling, backup, audit, integration test layers).
- Evidence: `backend/src/main/resources/db/migration/V1__initial_schema.sql:8`, `backend/src/main/java/com/viewer/revisions/RetentionJob.java:60`, `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:34`

### 5.1 Prompt understanding and requirement fit
- Conclusion: **Partial Pass**
- Rationale: Strong alignment on offline-first, RBAC, auditing, revisioning, markups; key semantics weakened in compare rendering and revision retention/storage interpretation.
- Evidence: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:40`, `backend/src/main/java/com/viewer/audit/AuditService.java:18`, `frontend/src/app/views/revision-compare/revision-compare.component.ts:17`, `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:105`

### 6.1 Aesthetics (frontend)
- Conclusion: **Partial Pass**
- Rationale: UI is functionally organized and consistent, but compare and viewer flows are visually utilitarian and compare interaction is minimal (thumbnail metadata panels) rather than robust side-by-side sheet interaction.
- Evidence: `frontend/src/app/views/projects-list/projects-list.component.ts:104`, `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:70`, `frontend/src/app/views/revision-compare/revision-compare.component.ts:14`
- Manual verification note: Actual responsiveness and visual quality on target rugged laptop cannot be proven statically.

## 5. Issues / Suggestions (Severity-Rated)

### Blocker / High

1. **Severity: High**
- Title: Compare mode does not render two revisions side-by-side as drawings
- Conclusion: **Fail**
- Evidence: `frontend/src/app/views/revision-compare/revision-compare.component.ts:17`, `frontend/src/app/views/revision-compare/revision-compare.component.ts:27`, `backend/src/main/java/com/viewer/revisions/dto/CompareResponse.java:6`
- Impact: Prompt’s core compare workflow is reduced to thumbnail+metadata; users cannot perform true sheet-level visual comparison.
- Minimum actionable fix: Render both revision files in compare view (canvas/SVG panes), with synchronized zoom/pan optional; consume `fileUrl` and display full drawing content side-by-side.

2. **Severity: High**
- Title: Restore CLI exits with status 0 even when restore fails
- Conclusion: **Fail**
- Evidence: `backend/src/main/java/com/viewer/backup/RestoreRunner.java:71`, `backend/src/main/java/com/viewer/backup/RestoreRunner.java:75`
- Impact: Recovery drill automation/operators may treat failed restores as success; undermines reliability of point-in-time recovery drills.
- Minimum actionable fix: Return non-zero process exit code on restore failure and persist explicit failure event (`restore_events.outcome='FAILED'`).

3. **Severity: High**
- Title: Revision cap enforcement applies only to active/pinned revisions, not total stored revisions
- Conclusion: **Fail**
- Evidence: `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:103`, `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:114`, `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:163`
- Impact: System can accumulate more than 10 stored revisions per drawing over time, conflicting with prompt wording (“up to 10 stored revisions”).
- Minimum actionable fix: Enforce max 10 total retained revision rows per drawing (or explicitly revise contract and UI language to “10 visible/live revisions”).

### Medium

4. **Severity: Medium**
- Title: Session signing key is documented/configured as token HMAC key but unused
- Conclusion: **Partial Fail**
- Evidence: `README.md:112`, `backend/src/main/resources/application.yml:35`, `backend/src/main/java/com/viewer/config/AuthProperties.java:24`, `backend/src/main/java/com/viewer/auth/SessionService.java:45`
- Impact: Documentation-to-code inconsistency can mislead security review/operations; key rotation procedure is ineffective because key is not used.
- Minimum actionable fix: Either implement signed token verification using signing key, or remove/rename setting and documentation to match DB-backed opaque token model.

5. **Severity: Medium**
- Title: Compare mode is not discoverable from main viewer workflow
- Conclusion: **Partial Fail**
- Evidence: `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:41`, `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:68`, `frontend/src/app/app-routes.ts:43`
- Impact: Even existing compare page is difficult to reach in normal field workflow, reducing practical usability of revision comparison.
- Minimum actionable fix: Add explicit “Compare revisions” action in drawing viewer and route users with selected left/right revisions.

### Low

6. **Severity: Low**
- Title: Default admin credentials remain active if env vars are omitted
- Conclusion: **Partial Fail**
- Evidence: `backend/src/main/java/com/viewer/config/DataInitializer.java:32`, `backend/src/main/java/com/viewer/config/DataInitializer.java:35`
- Impact: Risky default in misconfigured deployments.
- Minimum actionable fix: Fail startup when defaults are used in non-dev profile, or force one-time password bootstrap flow.

## 6. Security Review Summary

- Authentication entry points: **Pass**
  - Evidence: Login/session/logout/change-password implemented with cookie session model and lockout checks.
  - Evidence refs: `backend/src/main/java/com/viewer/auth/AuthController.java:36`, `backend/src/main/java/com/viewer/auth/AuthService.java:52`

- Route-level authorization: **Pass**
  - Evidence: `/api/**` requires auth; admin routes protected by `@PreAuthorize` and role guard.
  - Evidence refs: `backend/src/main/java/com/viewer/config/SecurityConfig.java:43`, `backend/src/main/java/com/viewer/admin/UserAdminController.java:21`

- Object-level authorization: **Pass**
  - Evidence: Project scoping enforced via `ProjectAuthorizationService` and reused in drawing/revision/markup/viewer flows.
  - Evidence refs: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:28`, `backend/src/main/java/com/viewer/viewer/ViewerStateService.java:223`, `backend/src/main/java/com/viewer/markups/MarkupService.java:203`

- Function-level authorization: **Pass**
  - Evidence: Privileged state-changing operations (pin/unpin/soft-delete/import/admin APIs/backups/audit exports) are admin-gated.
  - Evidence refs: `backend/src/main/java/com/viewer/revisions/RevisionController.java:41`, `backend/src/main/java/com/viewer/drawings/DrawingImportController.java:31`, `backend/src/main/java/com/viewer/backup/BackupController.java:18`

- Tenant/user data isolation: **Pass**
  - Evidence: Viewer receives 404 on unassigned project/object paths; search scope is assignment-filtered.
  - Evidence refs: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:42`, `backend/src/main/java/com/viewer/search/SearchService.java:71`

- Admin/internal/debug protection: **Partial Pass**
  - Evidence: Admin APIs protected; actuator exposure limited to health endpoint.
  - Evidence refs: `backend/src/main/java/com/viewer/audit/AuditAdminController.java:21`, `backend/src/main/resources/application.yml:55`
  - Note: Restore operation reliability has failure-signaling weakness (see High issue #2).

## 7. Tests and Logging Review

- Unit tests: **Pass**
  - Evidence: Extensive backend unit coverage for auth, rate limiting, RBAC, parsing, markups, backup, retention.
  - Evidence refs: `backend/src/test/java/com/viewer/auth/AuthServiceTest.java:64`, `backend/src/test/java/com/viewer/config/RateLimitFilterTest.java:40`, `backend/src/test/java/com/viewer/projects/ProjectAuthorizationServiceTest.java:54`

- API/integration tests: **Pass**
  - Evidence: Rich API suites cover auth, RBAC, import, markups, revisions, search, backup boundaries, SPA integration.
  - Evidence refs: `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:34`, `API_tests/src/test/java/com/viewer/api/FullInvariantApiTest.java:38`, `API_tests/src/test/java/com/viewer/api/FullstackJourneyE2ETest.java:67`

- Logging categories/observability: **Partial Pass**
  - Evidence: Domain audit trail is comprehensive and queryable/exportable; operational logs exist for scheduled jobs.
  - Evidence refs: `backend/src/main/java/com/viewer/audit/AuditService.java:18`, `backend/src/main/java/com/viewer/revisions/RetentionJob.java:63`, `backend/src/main/java/com/viewer/backup/BackupScheduledJob.java:27`
  - Gap: restore failure signaling/telemetry is weak due success exit behavior.

- Sensitive-data leakage risk in logs/responses: **Pass**
  - Evidence: admin user responses avoid password hashes; audit export applies masking.
  - Evidence refs: `backend/src/main/java/com/viewer/admin/dto/UserResponse.java:1`, `backend/src/main/java/com/viewer/audit/AuditAdminController.java:86`, `backend/src/main/java/com/viewer/audit/AuditMask.java:15`, `API_tests/src/test/java/com/viewer/api/UsersAdminApiTest.java:24`

## 8. Test Coverage Assessment (Static Audit)

### 8.1 Test Overview
- Unit tests exist: backend JUnit suite under `backend/src/test/java`.
- API/integration tests exist: RestAssured suite under `API_tests/src/test/java`.
- Frontend component tests exist: Karma/Jasmine (`frontend/src/**/*.spec.ts`).
- E2E browser tests exist: Playwright config and tests (`frontend/e2e/*`, `frontend/playwright.config.ts`).
- Documented test commands exist: `README.md:128`, `run_tests.sh:38`.
- Framework evidence: `backend/pom.xml:96`, `API_tests/pom.xml:22`, `frontend/package.json:9`, `frontend/karma.conf.js:1`.

### 8.2 Coverage Mapping Table

| Requirement / Risk Point | Mapped Test Case(s) | Key Assertion / Fixture / Mock | Coverage Assessment | Gap | Minimum Test Addition |
|---|---|---|---|---|---|
| Auth login/session/logout + 401 | `API_tests/src/test/java/com/viewer/api/AuthApiTest.java:25` | 200 login + cookies + 401 unauthenticated assertions | sufficient | None major | N/A |
| Lockout (5 fails/30m, locked response) | `backend/src/test/java/com/viewer/auth/AuthServiceTest.java:82`, `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:136` | lock state + 423 on next attempt | sufficient | None major | N/A |
| Rate limit 120/min per user | `backend/src/test/java/com/viewer/config/RateLimitFilterTest.java:41`, `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:36` | 121st returns 429 + Retry-After | sufficient | None major | N/A |
| Viewer project isolation (404 vs 403) | `API_tests/src/test/java/com/viewer/api/ProjectsApiTest.java:81`, `backend/src/test/java/com/viewer/projects/ProjectAuthorizationServiceTest.java:54` | assigned visible, unassigned 404 | sufficient | None major | N/A |
| Import validation + dedupe + 200 cap | `API_tests/src/test/java/com/viewer/api/DrawingImportApiTest.java:25`, `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:73` | mixed results, duplicate status, >200 rejected | basically covered | No direct API test for cross-project SHA reuse | add API test proving same SHA accepted in different project |
| Revision soft-delete visibility split admin/viewer | `API_tests/src/test/java/com/viewer/api/RevisionsApiTest.java:25` | admin sees soft-deleted, viewer does not | sufficient | None major | N/A |
| Compare endpoint object scoping | `API_tests/src/test/java/com/viewer/api/RevisionsApiTest.java:89` | foreign revision in compare returns 404 | sufficient | UI rendering quality not covered | add frontend integration test for side-by-side full drawing render |
| Markup validation + delete + export PNG | `API_tests/src/test/java/com/viewer/api/MarkupsApiTest.java:26`, `backend/src/test/java/com/viewer/markups/MarkupValidatorTest.java:1` | 400 invalid geometry/color, export PNG response | sufficient | No tenant-cross-project markup access negative test | add API test for viewer from other project attempting markup read/write |
| Audit filtering/export + masking | `API_tests/src/test/java/com/viewer/api/AuditAndSearchApiTest.java:25`, `backend/src/test/java/com/viewer/audit/AuditMaskTest.java:15` | filter by action, CSV export, hash masking | basically covered | No explicit before/after completeness assertion for all mutable entities | add tests asserting before/after fields on markup/project/user updates |
| Backup run-now + listing | `API_tests/src/test/java/com/viewer/api/ApiBoundaryTest.java:106`, `API_tests/src/test/java/com/viewer/api/BackupsApiTest.java:47` | run-now 201 + list includes new archive | basically covered | Restore failure exit code behavior not tested | add integration test for restore failure path expecting non-zero exit/FAILED event |

### 8.3 Security Coverage Audit
- Authentication: **Covered meaningfully** (login/session/logout, bad creds, lockout, csrf).
  - Evidence: `API_tests/src/test/java/com/viewer/api/AuthApiTest.java:45`, `API_tests/src/test/java/com/viewer/api/ApiEdgeCaseTest.java:41`
- Route authorization: **Covered meaningfully** (viewer forbidden from admin routes).
  - Evidence: `API_tests/src/test/java/com/viewer/api/UsersAdminApiTest.java:35`, `API_tests/src/test/java/com/viewer/api/BackupsApiTest.java:26`
- Object-level authorization: **Basically covered** (unassigned project 404, compare scoping).
  - Evidence: `API_tests/src/test/java/com/viewer/api/ProjectsApiTest.java:133`, `API_tests/src/test/java/com/viewer/api/RevisionsApiTest.java:89`
  - Gap: not enough negative tests for cross-project markup/file operations by non-assigned viewers.
- Tenant/data isolation: **Basically covered** (search and project listing scoped for viewer).
  - Evidence: `API_tests/src/test/java/com/viewer/api/AuditAndSearchApiTest.java:112`, `API_tests/src/test/java/com/viewer/api/ProjectsApiTest.java:124`
- Admin/internal protection: **Covered** for admin APIs + actuator health exposure.
  - Evidence: `API_tests/src/test/java/com/viewer/api/HardeningApiTest.java:34`, `backend/src/main/resources/application.yml:55`

### 8.4 Final Coverage Judgment
- **Partial Pass**
- Covered well: authentication, lockout, CSRF, basic RBAC, import boundaries, revision and markup workflows, audit/search paths.
- Remaining gaps that could hide severe defects despite passing tests: compare UI functional fidelity, strict revision storage-cap semantics, restore failure signaling/exit correctness, and deeper cross-project negative-path tests for some object-level operations.

## 9. Final Notes
- This audit is static-only; no runtime behavior was claimed as verified.
- Root-cause issues were prioritized over duplicated symptoms.
- Strong conclusions above are tied to file:line evidence.
