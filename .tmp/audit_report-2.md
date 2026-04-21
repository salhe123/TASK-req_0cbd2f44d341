# Delivery Acceptance and Project Architecture Audit (Static-Only)

## 1. Verdict
- Overall conclusion: **Partial Pass**

## 2. Scope and Static Verification Boundary
- Reviewed:
  - Documentation/config: `README.md`, `COVERAGE.md`, `CONTRACT_CHANGES.md`, `docker-compose.yml`, backend/frontend manifests.
  - Backend architecture/security/business logic: auth/session, RBAC/authz, projects/drawings/revisions/markups/search/audit/backup/retention modules.
  - Frontend role flows and feature wiring: routes, admin/user screens, drawing viewer, compare, import, audit/search views.
  - Tests and logging implementation (unit/API/E2E test code and test config), without execution.
- Not reviewed/executed:
  - No runtime execution of app/tests/Docker/browser flows.
  - No network, environment, or performance validation.
- Intentionally not executed:
  - Project start, tests, Docker, external services.
- Manual verification required for claims involving runtime behavior:
  - Embedded-Postgres startup/portability on target field hardware.
  - Actual viewer interaction smoothness/perf under large drawings.
  - Backup/restore command success on target OS.

## 3. Repository / Requirement Mapping Summary
- Prompt core goal mapped: offline construction drawing viewer + markup management with strict role isolation, revision workflows, audit trail, and local-only operation.
- Main implementation areas mapped:
  - Backend: Spring Boot API + JPA/Flyway PostgreSQL schema (`backend/src/main/**`, migrations).
  - Frontend: Angular SPA canvas viewer/admin modules (`frontend/src/app/**`).
  - Security: session-cookie auth filter, method guards, project-level authorization service.
  - Operations: retention/reaper/backup/restore/audit query/export.
  - Testing: backend JUnit, API RestAssured suite, Angular/Karma and Playwright suites.

## 4. Section-by-section Review

### 4.1 Hard Gates
#### 4.1.1 Documentation and static verifiability
- Conclusion: **Partial Pass**
- Rationale: Startup/build/config instructions are substantial and traceable, but deployment contract is internally inconsistent (embedded JDK-only vs explicit external PostgreSQL requirement in the same README), which weakens static verifiability.
- Evidence:
  - Embedded/JDK-only claim: `README.md:5`, `README.md:7`, `README.md:48`
  - Conflicting external PostgreSQL-required statement: `README.md:158`, `README.md:162`
  - Config/env docs present: `README.md:102`
  - Build path including SPA packaging documented: `README.md:32`, `backend/Dockerfile:19`
- Manual verification note: confirm actual launch path used in acceptance environment.

#### 4.1.2 Material deviation from Prompt
- Conclusion: **Partial Pass**
- Rationale: Most core flows align, but measurement is not derived from embedded drawing scale metadata; instead it depends on default/manual `scaleFactor`.
- Evidence:
  - DXF parser extracts only `$SHEETNAME`, `$INSUNITS`, layer data (no scale extraction): `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:11`, `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:87`
  - `Drawing.scaleFactor` defaults to `1.0`: `backend/src/main/java/com/viewer/drawings/Drawing.java:39`
  - Import path sets `nativeUnit` but not scale from file: `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:101`
  - Measurement uses stored `scaleFactor`: `backend/src/main/java/com/viewer/viewer/ViewerStateService.java:146`

### 4.2 Delivery Completeness
#### 4.2.1 Coverage of explicit core requirements
- Conclusion: **Partial Pass**
- Rationale: Project covers most explicit requirements (RBAC, import caps, revisions, compare, audit, search, retention, backup), but embedded-scale-derived measurement requirement is not fully met.
- Evidence:
  - 200-file cap: `backend/src/main/java/com/viewer/drawings/DrawingImportService.java:21`
  - Revision cap logic (10): `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:116`
  - Compare endpoint: `backend/src/main/java/com/viewer/revisions/RevisionController.java:32`
  - Audit ring buffer 10,000: `backend/src/main/resources/db/migration/V2__audit_trigger.sql:11`
  - Search across projects/drawings/markups: `backend/src/main/java/com/viewer/search/SearchService.java:57`

#### 4.2.2 End-to-end deliverable vs partial/demo
- Conclusion: **Pass**
- Rationale: Full multi-module structure, docs, backend/frontend/test suites, migrations, and operational jobs are present; not a fragment/demo.
- Evidence:
  - Project structure: `backend/src/main/java/**`, `frontend/src/app/**`, `API_tests/**`
  - README and run/test docs: `README.md:21`, `run_tests.sh:2`

### 4.3 Engineering and Architecture Quality
#### 4.3.1 Structure and decomposition
- Conclusion: **Pass**
- Rationale: Reasonable modular decomposition by domain (auth, projects, drawings, revisions, markups, audit, backup, viewer/search), with separated controllers/services/repositories.
- Evidence:
  - Module split visible under `backend/src/main/java/com/viewer/*`
  - Security and filter config separation: `backend/src/main/java/com/viewer/config/SecurityConfig.java:23`, `backend/src/main/java/com/viewer/config/FilterRegistrationConfig.java:14`

#### 4.3.2 Maintainability/extensibility
- Conclusion: **Partial Pass**
- Rationale: Overall maintainable; however role UX is mostly one shared frontend view with conditional controls, reducing clear separation of administrator vs viewer experiences requested by prompt.
- Evidence:
  - Same route/component for both roles: `frontend/src/app/app-routes.ts:40`
  - Role-conditional behavior in one component: `frontend/src/app/views/projects-list/projects-list.component.ts:25`, `frontend/src/app/views/projects-list/projects-list.component.ts:72`

### 4.4 Engineering Details and Professionalism
#### 4.4.1 Error handling/logging/validation/API design
- Conclusion: **Pass**
- Rationale: Strong validation and centralized error envelope; meaningful audit and operational logging are implemented.
- Evidence:
  - Global error handling: `backend/src/main/java/com/viewer/common/GlobalExceptionHandler.java:20`
  - Markup validation limits (including 500-char pin note): `backend/src/main/java/com/viewer/markups/MarkupValidator.java:18`, `backend/src/main/java/com/viewer/markups/MarkupValidator.java:37`
  - Audit recording service: `backend/src/main/java/com/viewer/audit/AuditService.java:18`

#### 4.4.2 Product-like vs demo-like
- Conclusion: **Pass**
- Rationale: Includes governance, retention, backup/restore, RBAC, and multi-layer testing strategy beyond demo level.
- Evidence:
  - Retention/reaper jobs: `backend/src/main/java/com/viewer/revisions/RetentionJob.java:60`, `backend/src/main/java/com/viewer/revisions/ReaperJob.java:51`
  - Backup/restore pipeline: `backend/src/main/java/com/viewer/backup/BackupService.java:52`, `backend/src/main/java/com/viewer/backup/RestoreRunner.java:53`

### 4.5 Prompt Understanding and Requirement Fit
#### 4.5.1 Business goal, scenario, implicit constraints fit
- Conclusion: **Partial Pass**
- Rationale: Strong fit on offline-first role-scoped drawing workflows; notable mismatch remains on measurement-scale semantics and partially merged admin/viewer landing UX.
- Evidence:
  - RBAC + project scoping: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:28`
  - Viewer tools and revision workflows: `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:103`
  - Scale mismatch evidence: `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:11`, `backend/src/main/java/com/viewer/drawings/Drawing.java:39`

### 4.6 Aesthetics (frontend/full-stack)
#### 4.6.1 Visual and interaction quality
- Conclusion: **Pass**
- Rationale: Functional hierarchy and interaction feedback are present (hover/active states, loading/error states, tool states). Design is utilitarian but coherent.
- Evidence:
  - Distinct functional regions and controls: `frontend/src/app/views/drawing-viewer/drawing-viewer.component.ts:33`, `frontend/src/app/canvas/canvas-viewer.component.ts:18`
  - Basic interaction feedback/states: `frontend/src/app/canvas/canvas-viewer.component.ts:64`, `frontend/src/app/views/projects-list/projects-list.component.ts:55`

## 5. Issues / Suggestions (Severity-Rated)

### Blocker / High
1. **Severity: High**
- Title: Measurement is not derived from embedded drawing scale metadata
- Conclusion: **Fail**
- Evidence:
  - Parser only extracts units/sheet/layers (no scale metadata extraction): `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:11`, `backend/src/main/java/com/viewer/drawings/parse/DxfScanner.java:87`
  - Scale factor defaults to `1.0`: `backend/src/main/java/com/viewer/drawings/Drawing.java:39`
  - Import pipeline does not set scale from file metadata: `backend/src/main/java/com/viewer/drawings/FileImportPipeline.java:101`
  - Measurement consumes stored factor: `backend/src/main/java/com/viewer/viewer/ViewerStateService.java:146`
- Impact: Distances can be systematically incorrect unless manually calibrated, violating a core prompt behavior.
- Minimum actionable fix: Parse and persist drawing scale metadata during import (DXF/SVG where available), and use that parsed value as authoritative default for measurements.

### Medium
2. **Severity: Medium**
- Title: Deployment documentation is internally contradictory for static verification
- Conclusion: **Partial Fail**
- Evidence:
  - JDK-only embedded default path documented: `README.md:5`, `README.md:48`
  - Later states PostgreSQL external requirement: `README.md:158`, `README.md:162`
- Impact: Reviewers/operators cannot rely on one unambiguous startup contract from static docs alone.
- Minimum actionable fix: Normalize README deployment section into one authoritative default path, then explicitly list optional alternatives and when each applies.

3. **Severity: Medium**
- Title: Admin/viewer landing experiences are mostly merged into one route/component
- Conclusion: **Partial Fail**
- Evidence:
  - Same route for both roles: `frontend/src/app/app-routes.ts:40`
  - Role behavior toggled inside shared project list UI: `frontend/src/app/views/projects-list/projects-list.component.ts:25`, `frontend/src/app/views/projects-list/projects-list.component.ts:72`
- Impact: Weakens strict “two distinct experiences” interpretation from prompt and can increase UX coupling risk.
- Minimum actionable fix: Create role-specific landing containers (admin dashboard vs viewer project workspace) with clearer separation while reusing shared subcomponents.

4. **Severity: Medium**
- Title: Security integration coverage gap for cross-project object-level access on some endpoints
- Conclusion: **Insufficient coverage**
- Evidence:
  - Markup API integration tests focus on admin CRUD/validation, not viewer cross-project denial cases: `API_tests/src/test/java/com/viewer/api/MarkupsApiTest.java:24`
  - Viewer-state API tests cover auth and functional behavior but not explicit cross-project object-isolation attempts: `API_tests/src/test/java/com/viewer/api/ViewerStateApiTest.java:24`
- Impact: Severe object-level authorization regressions could survive with current tests.
- Minimum actionable fix: Add API/E2E tests where a viewer assigned to project A attempts markups/viewer-state/file/layer access for project B and must receive 404/403 per policy.

### Low
5. **Severity: Low**
- Title: Built artifacts are committed in repository tree (`backend/target/**`)
- Conclusion: **Quality issue**
- Evidence:
  - Presence of compiled/class artifact paths in repo listing (e.g. `backend/target/classes/**`, `backend/target/test-classes/**`).
- Impact: Audit noise, potential stale artifact confusion, and repository bloat.
- Minimum actionable fix: Remove generated artifacts from VCS and enforce via `.gitignore` plus clean CI build.

## 6. Security Review Summary
- Authentication entry points: **Pass**
  - Evidence: session-cookie auth filter and login endpoint gating: `backend/src/main/java/com/viewer/auth/SessionAuthenticationFilter.java:45`, `backend/src/main/java/com/viewer/config/SecurityConfig.java:38`
- Route-level authorization: **Pass**
  - Evidence: admin route guards via `@PreAuthorize`: `backend/src/main/java/com/viewer/admin/UserAdminController.java:21`, `backend/src/main/java/com/viewer/backup/BackupController.java:18`
- Object-level authorization: **Pass (implementation), Partial Pass (test coverage)**
  - Evidence: project-scoped access enforcement: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:28`, `backend/src/main/java/com/viewer/markups/MarkupService.java:197`, `backend/src/main/java/com/viewer/viewer/ViewerStateService.java:219`
- Function-level authorization: **Pass**
  - Evidence: mutating admin-only operations (pin/unpin/soft-delete/import/user admin): `backend/src/main/java/com/viewer/revisions/RevisionController.java:41`, `backend/src/main/java/com/viewer/drawings/DrawingImportController.java:31`
- Tenant/user data isolation: **Pass (implementation), Partial Pass (integration evidence)**
  - Evidence: 404 anti-enumeration and assignment-based checks: `backend/src/main/java/com/viewer/projects/ProjectAuthorizationService.java:14`, `backend/src/main/java/com/viewer/revisions/RevisionService.java:130`
- Admin/internal/debug protection: **Pass**
  - Evidence: actuator exposure limited to health endpoint: `backend/src/main/resources/application.yml:60`; audit/admin endpoints role-guarded: `backend/src/main/java/com/viewer/audit/AuditAdminController.java:21`

## 7. Tests and Logging Review
- Unit tests: **Pass**
  - Evidence: extensive backend unit tests across auth/import/revision/markup/security filters (e.g. `backend/src/test/java/com/viewer/auth/AuthServiceTest.java:24`, `backend/src/test/java/com/viewer/config/RateLimitFilterTest.java:25`).
- API/integration tests: **Partial Pass**
  - Evidence: broad RestAssured suite exists (`API_tests/src/test/java/com/viewer/api/*.java`) but some object-isolation paths remain under-tested.
- Logging categories/observability: **Pass**
  - Evidence: audit action persistence and scheduled job logs: `backend/src/main/java/com/viewer/audit/AuditService.java:18`, `backend/src/main/java/com/viewer/revisions/RetentionJob.java:63`, `backend/src/main/java/com/viewer/backup/BackupScheduledJob.java:27`
- Sensitive-data leakage risk in logs/responses: **Pass (with residual risk monitoring)**
  - Evidence: audit masking in list/export paths: `backend/src/main/java/com/viewer/audit/AuditMask.java:15`, `backend/src/main/java/com/viewer/audit/dto/AuditLogEntry.java:23`; admin user DTO excludes password hash by design.

## 8. Test Coverage Assessment (Static Audit)

### 8.1 Test Overview
- Unit tests exist: backend JUnit + Mockito (`backend/src/test/java/**`), frontend Jasmine/Karma specs (`frontend/src/app/**/*.spec.ts`).
- API integration tests exist: RestAssured (`API_tests/src/test/java/com/viewer/api/**`).
- Browser E2E exists: Playwright (`frontend/e2e/*.spec.ts`).
- Test frameworks/config:
  - Backend Maven/JUnit/JaCoCo gate: `backend/pom.xml:128`
  - Frontend Karma + 90% thresholds: `frontend/karma.conf.js:18`
  - API tests Maven/Surefire: `API_tests/pom.xml:50`
- Test commands documented: `README.md:129`, `run_tests.sh:38`

### 8.2 Coverage Mapping Table
| Requirement / Risk Point | Mapped Test Case(s) | Key Assertion / Fixture / Mock | Coverage Assessment | Gap | Minimum Test Addition |
|---|---|---|---|---|---|
| Auth login/session/logout | `API_tests/.../AuthApiTest.java:25` | Login 200 + cookies, logout invalidates session (`AuthApiTest.java:31`, `AuthApiTest.java:100`) | sufficient | None major | Add explicit session idle-timeout expiry boundary test |
| Lockout after failed logins | `backend/.../AuthServiceTest.java:82`, `API_tests/.../UsersAdminApiTest.java:59` | 5 failures lock account and unlock flow | basically covered | API test for exact 30-min unlock window absent | Add clock-controlled integration test/profile for window expiry |
| CSRF protection on state-changing endpoints | `API_tests/.../AuthApiTest.java:108`, `ProjectsApiTest.java:195` | Missing `X-XSRF-TOKEN` -> 403 | sufficient | Not all endpoints sampled | Add one parametrized CSRF suite over all mutating routes |
| Viewer project isolation (404 anti-enumeration) | `API_tests/.../ProjectsApiTest.java:81`, `backend/.../ProjectAuthorizationServiceTest.java:54` | Unassigned project lookup returns 404 | sufficient | None major | Add negative tests on additional resource types |
| Drawing import limits/dedupe/revision behavior | `backend/.../DrawingImportServiceTest.java:66`, `API_tests/.../DrawingImportApiTest.java:25` | >200 rejected; duplicate hash handled | sufficient | No integration test for exactly 200 accepted | Add API test with boundary count 200 |
| Revision visibility and role restrictions | `API_tests/.../RevisionsApiTest.java:25` | Viewer cannot see soft-deleted revision; cannot pin | sufficient | None major | Add regression for pinned-only edge case |
| Markup validation and CRUD | `API_tests/.../MarkupsApiTest.java:26`, `backend/.../MarkupValidatorTest.java` | PIN color restriction, point limits, delete behavior | basically covered | Missing cross-project viewer isolation integration test | Add viewer-from-project-B access attempts to project-A revision markups |
| Viewer-state + measurement core behavior | `API_tests/.../ViewerStateApiTest.java:26` | Zoom/rotation validation, measure endpoint output | basically covered | Embedded-scale extraction correctness not tested/implemented | Add import-scale parsing tests + API assertions of scale-derived distances |
| Audit retention/masking | `backend/.../AuditRingBufferTest.java:64`, `backend/.../AuditMaskTest.java:16`, `API_tests/.../AuditAndSearchApiTest.java:39` | 10k cap and mask behavior | sufficient | None major | Add end-to-end test for masked fields in list endpoint response |
| Rate limiting 120/min/user | `backend/.../RateLimitFilterTest.java:41` | 121st request => 429 | basically covered | Missing API-level verification through full stack | Add RestAssured test forcing 429 against running API |

### 8.3 Security Coverage Audit
- Authentication: **Covered well** (unit + API tests).
- Route authorization: **Covered well** (admin/viewer endpoint checks in API tests).
- Object-level authorization: **Partially covered**; strong project/revision checks are tested, but markups/viewer-state cross-project denial is not fully represented in API/E2E tests.
- Tenant/data isolation: **Partially covered**; project list/get/search/revision visibility have coverage, but some resource types remain gap-prone.
- Admin/internal protection: **Covered well** for audit/backups/user-admin access restrictions.

### 8.4 Final Coverage Judgment
**Partial Pass**
- Major covered risks: auth/session/CSRF, project scoping, import limits/dedupe, revision authorization, audit ring-buffer/masking, and core viewer interactions.
- Remaining uncovered risks that could still allow severe defects while tests pass: cross-project object-level leakage on markups/viewer-state/file paths and missing scale-metadata-derived measurement verification.

## 9. Final Notes
- Static evidence shows a substantial, near-complete delivery with strong security architecture and testing discipline.
- Primary acceptance risk is requirement-fit drift on measurement scale derivation plus a few medium-level verification/coverage/documentation gaps.
