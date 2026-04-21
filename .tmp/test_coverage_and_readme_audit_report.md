# Test Coverage Audit

## Project Type Detection
- README top declaration (`backend|fullstack|web|android|ios|desktop`): **MISSING**.
- Inferred type (light inspection): **fullstack** (`backend/` Spring Boot + `frontend/` Angular + Playwright E2E).

## Backend Endpoint Inventory

### API + health endpoints (resolved)
1. `POST /api/auth/login`
2. `POST /api/auth/logout`
3. `GET /api/auth/session`
4. `POST /api/auth/change-password`
5. `GET /api/projects`
6. `GET /api/projects/{id}`
7. `POST /api/projects`
8. `PUT /api/projects/{id}`
9. `DELETE /api/projects/{id}`
10. `GET /api/projects/{id}/assignments`
11. `POST /api/projects/{id}/assignments`
12. `DELETE /api/projects/{id}/assignments/{userId}`
13. `GET /api/projects/{projectId}/drawings`
14. `PATCH /api/drawings/{drawingId}`
15. `POST /api/projects/{projectId}/drawings:batch-import`
16. `GET /api/drawings/{drawingId}/viewer-state`
17. `PUT /api/drawings/{drawingId}/viewer-state`
18. `GET /api/drawings/{drawingId}/revisions/{revisionId}/layers`
19. `POST /api/drawings/{drawingId}/revisions/{revisionId}/measure`
20. `GET /api/drawings/{drawingId}/revisions/{revisionId}/file`
21. `GET /api/drawings/{drawingId}/revisions/{revisionId}/thumbnail`
22. `GET /api/drawings/{drawingId}/revisions`
23. `GET /api/drawings/{drawingId}/revisions/compare`
24. `POST /api/drawings/{drawingId}/revisions/{revisionId}:pin`
25. `POST /api/drawings/{drawingId}/revisions/{revisionId}:unpin`
26. `POST /api/drawings/{drawingId}/revisions/{revisionId}:soft-delete`
27. `GET /api/revisions/{revisionId}/markups`
28. `POST /api/revisions/{revisionId}/markups`
29. `PUT /api/revisions/{revisionId}/markups/{markupId}`
30. `DELETE /api/revisions/{revisionId}/markups/{markupId}`
31. `POST /api/revisions/{revisionId}/markups:copy-to-revision`
32. `POST /api/revisions/{revisionId}/markups:export-png`
33. `GET /api/search`
34. `GET /api/admin/users`
35. `GET /api/admin/users/{id}`
36. `POST /api/admin/users`
37. `PUT /api/admin/users/{id}`
38. `PUT /api/admin/users/{id}/unlock`
39. `POST /api/admin/users/{id}/reset-password`
40. `DELETE /api/admin/users/{id}`
41. `GET /api/admin/backups`
42. `POST /api/admin/backups/run-now`
43. `GET /api/admin/audit/logs`
44. `GET /api/admin/audit/logs/export`
45. `GET /actuator/health`

### SPA fallback routes (non-API controller mappings)
- `GET /`
- `GET /{path:[^\.]+}`
- `GET /{p1:[^\.]+}/{p2:[^\.]+}`
- `GET /{p1:[^\.]+}/{p2:[^\.]+}/{p3:[^\.]+}`
- `GET /{p1:[^\.]+}/{p2:[^\.]+}/{p3:[^\.]+}/{p4:[^\.]+}`

## API Test Mapping Table

| Endpoint | Covered | Test type | Test files | Evidence |
|---|---|---|---|---|
| `POST /api/auth/login` | yes | true no-mock HTTP | `API_tests/.../AuthApiTest.java`, `HealthApiTest.java`, `backend/src/test/java/com/viewer/webslice/AuthControllerWebSliceTest.java` | `loginSucceedsWithSeededAdminCredentials`, `loginEndpointRejectsUnknownUsernameWithInvalidCredentials`, `loginWithSeededAdminReturns200WithSessionAndCsrfCookies` |
| `POST /api/auth/logout` | yes | true no-mock HTTP | `API_tests/.../AuthApiTest.java`, `FullstackJourneyE2ETest.java` | `logoutInvalidatesSession`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/auth/session` | yes | true no-mock HTTP | `API_tests/.../AuthApiTest.java`, `backend/src/test/java/com/viewer/webslice/AuthControllerWebSliceTest.java` | `sessionEndpointReturnsPayloadWhenAuthenticated`, `unauthenticatedSessionReturns401ApiErrorEnvelope` |
| `POST /api/auth/change-password` | yes | true no-mock HTTP | `API_tests/.../AuthApiTest.java`, `ApiEdgeCaseTest.java` | `changePasswordRoundTripRotatesTheCredential`, `changePasswordWithWrongCurrentPasswordReturnsInvalidCredentials` |
| `GET /api/projects` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `SpaIntegrationE2ETest.java`, `backend/src/test/java/com/viewer/webslice/ProjectControllerWebSliceTest.java` | `adminFullCrudRoundTrip`, `authenticatedApiWorkflowStaysConsistentOnTheSameHostAsSpa`, `adminFullCrudRoundTripGoesThroughRealMvcStack` |
| `GET /api/projects/{id}` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `backend/src/test/java/com/viewer/webslice/ProjectControllerWebSliceTest.java` | `adminFullCrudRoundTrip`, `adminFullCrudRoundTripGoesThroughRealMvcStack` |
| `POST /api/projects` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `backend/src/test/java/com/viewer/webslice/ProjectControllerWebSliceTest.java` | `adminFullCrudRoundTrip`, `adminFullCrudRoundTripGoesThroughRealMvcStack` |
| `PUT /api/projects/{id}` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `ApiEdgeCaseTest.java` | `adminFullCrudRoundTrip`, `projectUpdateRejectsRetentionDaysOutsideAllowedRange` |
| `DELETE /api/projects/{id}` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `frontend/e2e/projects-list.spec.ts` | `adminFullCrudRoundTrip`, `renders a newly created project as a list item` |
| `GET /api/projects/{id}/assignments` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `ApiEdgeCaseTest.java` | `assignmentListReturnsMember`, `duplicateAssignmentIsIdempotent` |
| `POST /api/projects/{id}/assignments` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java`, `RevisionsApiTest.java` | `viewerListIsFilteredAnd404OnUnassigned`, `setupTwoRevisionsOnOneDrawing` |
| `DELETE /api/projects/{id}/assignments/{userId}` | yes | true no-mock HTTP | `API_tests/.../ProjectsApiTest.java` | `viewerListIsFilteredAnd404OnUnassigned` |
| `GET /api/projects/{projectId}/drawings` | **no (no direct backend HTTP evidence)** | unit-only/indirect | `frontend/src/app/views/projects-list/projects-list.component.spec.ts` | Frontend unit uses mocked HTTP (`HttpTestingController`) for `/api/projects/p-1/drawings`; no direct server-route HTTP assertion found |
| `PATCH /api/drawings/{drawingId}` | **no** | none found | — | No `.patch(...)` or equivalent HTTP tests found in `API_tests`/`backend webslice` |
| `POST /api/projects/{projectId}/drawings:batch-import` | yes | true no-mock HTTP | `API_tests/.../DrawingImportApiTest.java`, `backend/src/test/java/com/viewer/webslice/DrawingImportControllerWebSliceTest.java` | `mixedBatchProducesPerFileResultArray`, `multipartBatchImportGoesThroughRealServletAndResolver` |
| `GET /api/drawings/{drawingId}/viewer-state` | yes | true no-mock HTTP | `API_tests/.../ViewerStateApiTest.java` | `viewerStateFullRoundTripIncludingClampRejections` |
| `PUT /api/drawings/{drawingId}/viewer-state` | yes | true no-mock HTTP | `API_tests/.../ViewerStateApiTest.java`, `FullstackJourneyE2ETest.java` | `viewerStateFullRoundTripIncludingClampRejections`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/drawings/{drawingId}/revisions/{revisionId}/layers` | yes | true no-mock HTTP | `API_tests/.../ViewerStateApiTest.java`, `RevisionsApiTest.java` | `viewerStateFullRoundTripIncludingClampRejections`, `pinUnpinSoftDeleteFlowAndVisibility` |
| `POST /api/drawings/{drawingId}/revisions/{revisionId}/measure` | yes | true no-mock HTTP | `API_tests/.../ViewerStateApiTest.java` | `viewerStateFullRoundTripIncludingClampRejections`, `measurementOnFeetInchesDrawingFormatsAsFeetInches` |
| `GET /api/drawings/{drawingId}/revisions/{revisionId}/file` | yes | true no-mock HTTP | `API_tests/.../ViewerStateApiTest.java`, `FullstackJourneyE2ETest.java` | `viewerStateFullRoundTripIncludingClampRejections`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/drawings/{drawingId}/revisions/{revisionId}/thumbnail` | **no** | unit-only/indirect | `backend/src/test/java/com/viewer/revisions/RevisionControllerTest.java` | only DTO/value assertions (`thumbnail` URL string) in unit test; no HTTP request to thumbnail endpoint |
| `GET /api/drawings/{drawingId}/revisions` | yes | true no-mock HTTP | `API_tests/.../RevisionsApiTest.java`, `FullInvariantApiTest.java` | `pinUnpinSoftDeleteFlowAndVisibility`, `softDeletingRevisionDivergesAdminVsViewerVisibilityAndEmitsAudit` |
| `GET /api/drawings/{drawingId}/revisions/compare` | yes | true no-mock HTTP | `API_tests/.../RevisionsApiTest.java`, `ApiEdgeCaseTest.java` | `compareEndpointReturnsLeftAndRight`, `revisionCompareWithSameLeftAndRightIsAllowed` |
| `POST /api/drawings/{drawingId}/revisions/{revisionId}:pin` | yes | true no-mock HTTP | `API_tests/.../RevisionsApiTest.java` | `pinUnpinSoftDeleteFlowAndVisibility` |
| `POST /api/drawings/{drawingId}/revisions/{revisionId}:unpin` | yes | true no-mock HTTP | `API_tests/.../RevisionsApiTest.java` | `pinUnpinSoftDeleteFlowAndVisibility` |
| `POST /api/drawings/{drawingId}/revisions/{revisionId}:soft-delete` | yes | true no-mock HTTP | `API_tests/.../RevisionsApiTest.java`, `FullInvariantApiTest.java` | `pinUnpinSoftDeleteFlowAndVisibility`, `softDeletingRevisionDivergesAdminVsViewerVisibilityAndEmitsAudit` |
| `GET /api/revisions/{revisionId}/markups` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java`, `frontend/e2e/drawing-viewer.spec.ts` | `markupCrudRoundTripIncludingSoftDelete`, `opens a drawing, adds a PIN markup via UI...` |
| `POST /api/revisions/{revisionId}/markups` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java`, `frontend/e2e/drawing-viewer.spec.ts` | `markupCrudRoundTripIncludingSoftDelete`, `deleting a markup via UI removes it...` |
| `PUT /api/revisions/{revisionId}/markups/{markupId}` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java`, `ApiEdgeCaseTest.java` | `markupCrudRoundTripIncludingSoftDelete`, `markupUpdateRejectsInvalidGeometryAndLeavesOriginalIntact` |
| `DELETE /api/revisions/{revisionId}/markups/{markupId}` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java`, `FullstackJourneyE2ETest.java` | `markupCrudRoundTripIncludingSoftDelete`, `completeUserJourneyAcrossEveryMajorFeature` |
| `POST /api/revisions/{revisionId}/markups:copy-to-revision` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java` | `copyToRevisionSetsCopiedFromMarkupId` |
| `POST /api/revisions/{revisionId}/markups:export-png` | yes | true no-mock HTTP | `API_tests/.../MarkupsApiTest.java`, `FullstackJourneyE2ETest.java` | `pngExportReturnsImagePng`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/search` | yes | true no-mock HTTP | `API_tests/.../AuditAndSearchApiTest.java`, `FullstackJourneyE2ETest.java` | `searchMatchesProjectNameForAdmin`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/admin/users` | yes | true no-mock HTTP | `API_tests/.../UsersAdminApiTest.java` | `userResponseNeverExposesPasswordHash` |
| `GET /api/admin/users/{id}` | **no** | unit-only | `backend/src/test/java/com/viewer/admin/UserAdminControllerTest.java` | `getDelegatesToService` (direct controller invocation only) |
| `POST /api/admin/users` | yes | true no-mock HTTP | `API_tests/.../UsersAdminApiTest.java`, `ProjectsApiTest.java` | `viewerCannotHitAdminEndpoints`, `viewerListIsFilteredAnd404OnUnassigned` |
| `PUT /api/admin/users/{id}` | **no** | unit-only | `backend/src/test/java/com/viewer/admin/UserAdminControllerTest.java` | `updateDelegatesToService` (direct controller invocation only) |
| `PUT /api/admin/users/{id}/unlock` | yes | true no-mock HTTP | `API_tests/.../UsersAdminApiTest.java` | `unlockAfterFailedLogins` |
| `POST /api/admin/users/{id}/reset-password` | yes | true no-mock HTTP | `API_tests/.../UsersAdminApiTest.java`, `FullInvariantApiTest.java` | `resetPasswordRotatesCredentials`, `passwordResetRotatesCredentialsAndNeverExposesHash` |
| `DELETE /api/admin/users/{id}` | yes | true no-mock HTTP | `API_tests/.../UsersAdminApiTest.java`, `ProjectsApiTest.java` | `viewerCannotHitAdminEndpoints`, cleanup calls in multiple tests |
| `GET /api/admin/backups` | yes | true no-mock HTTP | `API_tests/.../BackupsApiTest.java`, `ApiBoundaryTest.java` | `adminCanListBackups`, `backupRunNowTriggersRealPgDump` |
| `POST /api/admin/backups/run-now` | yes | true no-mock HTTP | `API_tests/.../ApiBoundaryTest.java` | `backupRunNowTriggersRealPgDump` |
| `GET /api/admin/audit/logs` | yes | true no-mock HTTP | `API_tests/.../AuditAndSearchApiTest.java`, `FullstackJourneyE2ETest.java` | `auditListReturnsRecentEntries`, `completeUserJourneyAcrossEveryMajorFeature` |
| `GET /api/admin/audit/logs/export` | yes | true no-mock HTTP | `API_tests/.../AuditAndSearchApiTest.java` | `csvExportReturnsCsvContentTypeAndHeader` |
| `GET /actuator/health` | yes | true no-mock HTTP | `API_tests/.../HealthApiTest.java`, `HardeningApiTest.java` | `actuatorHealthReturnsUp`, `responsesCarryContentSecurityPolicyAndNosniffHeaders` |

## API Test Classification

1. **True No-Mock HTTP**
- `API_tests/src/test/java/com/viewer/api/*.java` (RestAssured against `API_BASE_URL` real server).
- `backend/src/test/java/com/viewer/webslice/*.java` (full Spring context + random port + TestRestTemplate).
- `frontend/e2e/*.spec.ts` (Playwright against live server; real HTTP via browser and `page.request`).

2. **HTTP with Mocking**
- **None found** in inspected API HTTP suites.

3. **Non-HTTP (unit / direct invocation)**
- Most `backend/src/test/java/com/viewer/**` non-`webslice` tests (controller/service/repository helper tests using Mockito + direct method calls).
- Frontend `*.spec.ts` unit/component tests using `HttpClientTestingModule` and `HttpTestingController` (mocked HTTP backend).

## Mock Detection

Detected mocking/stubbing (sample, non-exhaustive):
- `backend/src/test/java/com/viewer/auth/AuthControllerTest.java`: `authService = mock(AuthService.class)`.
- `backend/src/test/java/com/viewer/projects/ProjectControllerTest.java`: `service = mock(ProjectService.class)`.
- `backend/src/test/java/com/viewer/admin/UserAdminControllerTest.java`: `service = mock(UserAdminService.class)`.
- `backend/src/test/java/com/viewer/viewer/ViewerStateControllerTest.java`: `service = mock(ViewerStateService.class)`.
- `backend/src/test/java/com/viewer/drawings/FileImportPipelineTest.java`: mocks repository/storage/audit boundaries.
- `frontend/src/app/**/*.spec.ts`: uses `HttpClientTestingModule` + `HttpTestingController` (transport mocked on client side).

No `jest.mock`, `vi.mock`, or `sinon.stub` detected in repo tests.

## Coverage Summary
- Total API+health endpoints: **45**
- Endpoints with HTTP tests: **40**
- Endpoints with true no-mock HTTP tests: **40**
- HTTP coverage: **88.89%** (`40/45`)
- True API coverage: **88.89%** (`40/45`)

Uncovered API endpoints:
1. `GET /api/projects/{projectId}/drawings`
2. `PATCH /api/drawings/{drawingId}`
3. `GET /api/drawings/{drawingId}/revisions/{revisionId}/thumbnail`
4. `GET /api/admin/users/{id}`
5. `PUT /api/admin/users/{id}`

## Unit Test Summary

### Backend Unit Tests
- Present across controllers/services/repositories/jobs/filter/config/parsers/storage.
- Representative files:
  - Controllers: `backend/src/test/java/com/viewer/auth/AuthControllerTest.java`, `.../projects/ProjectControllerTest.java`, `.../admin/UserAdminControllerTest.java`, `.../markups/MarkupControllerTest.java`
  - Services: `.../auth/AuthServiceTest.java`, `.../projects/ProjectServiceTest.java`, `.../viewer/ViewerStateServiceTest.java`, `.../search/SearchServiceTest.java`, `.../backup/BackupServiceTest.java`
  - Repositories/jobs/middleware: `.../migration/FlywayMigrationTest.java`, `.../revisions/ReaperJobTest.java`, `.../config/RateLimitFilterTest.java`
- Important backend modules not adequately HTTP-tested:
  - `DrawingController` endpoints (`GET /api/projects/{projectId}/drawings`, `PATCH /api/drawings/{drawingId}`)
  - `UserAdminController` `GET/PUT` by id routes (unit-only, no real HTTP coverage)
  - `ViewerStateController.thumbnail` route

### Frontend Unit Tests (STRICT REQUIREMENT)
- Frontend test files: **present**
  - Component tests: `app.component.spec.ts`, `views/login/login.component.spec.ts`, `views/projects-list/projects-list.component.spec.ts`, `views/drawing-viewer/drawing-viewer.component.spec.ts`, `views/revision-compare/revision-compare.component.spec.ts`, `canvas/canvas-viewer.component.spec.ts`
  - Service/logic tests: `services/auth.service.spec.ts`, `services/projects.service.spec.ts`, `services/drawing.service.spec.ts`, `services/revisions.service.spec.ts`, `services/markups.service.spec.ts`, `canvas/viewport-transform.spec.ts`
- Frameworks/tools detected:
  - Angular TestBed (`@angular/core/testing`)
  - Jasmine (`describe/it/expect`)
  - Karma (`frontend/karma.conf.js`)
  - Angular HTTP testing module (`HttpClientTestingModule`, `HttpTestingController`)
- Components/modules covered:
  - App shell/auth nav, login view, projects list view, drawing viewer view, revision compare view, canvas viewer, core frontend services.
- Important frontend modules not tested (from inspected scope):
  - No clear spec found for admin flows (`/admin/projects/... import/assignments` UI routes), if implemented as separate components.

**Mandatory Verdict: Frontend unit tests: PRESENT**

### Cross-Layer Observation
- Backend and frontend are both tested, but backend API breadth is stronger than explicit backend HTTP coverage for some controller routes; frontend unit coverage is present and non-trivial.

## API Observability Check
- Overall: **mostly strong**.
- Strong evidence patterns:
  - explicit methods/paths in test code (`.get("/api/...")`, `.post("/api/...")`)
  - explicit request payload assertions (`req.request.body`, `.body(Map.of(...))`)
  - explicit response assertions (status + body fields + headers/cookies).
- Weak spots:
  - Some E2E browser flows validate UI outcomes without proving every underlying endpoint call explicitly (not sufficient to count certain endpoints as covered).

## Tests Check
- Success paths: strong coverage (CRUD, auth happy path, export/import flows).
- Failure/edge paths: strong coverage (401/403/404/423/429, CSRF mismatch/missing, validation bounds, malformed JSON, limits).
- Auth/permissions: strong coverage across admin/viewer boundaries.
- Integration boundaries: strong via real HTTP tests and web-slice tests.
- Over-mocking risk: moderate in unit suites (expected), but balanced by no-mock HTTP suites.
- `run_tests.sh` check: **Docker-based orchestration present**; no requirement to install host runtime packages in test harness.

## Test Coverage Score (0–100)
**79/100**

## Score Rationale
- Positive:
  - Large true no-mock HTTP surface (API tests + web-slice + Playwright).
  - Strong auth/security/error-path assertions.
  - Frontend unit tests are present and substantive.
- Deductions:
  - 5 backend endpoints lack direct HTTP coverage.
  - Two admin user endpoints and one drawing metadata endpoint only unit-tested or untested at route level.
  - Thumbnail delivery endpoint lacks direct HTTP verification.

## Key Gaps
1. Missing direct HTTP tests for `GET /api/projects/{projectId}/drawings`.
2. Missing direct HTTP tests for `PATCH /api/drawings/{drawingId}`.
3. Missing direct HTTP tests for `GET /api/drawings/{drawingId}/revisions/{revisionId}/thumbnail`.
4. Missing direct HTTP tests for `GET /api/admin/users/{id}` and `PUT /api/admin/users/{id}`.

## Confidence & Assumptions
- Confidence: **high** for route inventory and explicit HTTP-mapped coverage; **medium** for indirect browser-triggered endpoints (strictly not counted unless explicit evidence).
- Assumptions:
  - Endpoint inventory is based on static controller annotations + actuator configuration.
  - Coverage classification excludes inferred runtime side-effects not directly asserted in test code.

---

# README Audit

## Target README
- Checked: `README.md` at repo root.
- Exists: **yes**.

## High Priority Issues
1. README does not declare project type at top (`backend|fullstack|web|android|ios|desktop`) as required.
2. Environment guidance violates strict Docker-contained rule by documenting host package/runtime installs (`brew install`, `apt-get install`, local DB bootstrap, Node install note).
3. Auth demo credentials are incomplete for role coverage (admin shown; non-admin role credentials not provided).

## Medium Priority Issues
1. Verification section is not a clear end-to-end acceptance flow; it mostly documents backup curl and test execution, not explicit “how to confirm the system works” for normal user flows.
2. Startup instruction uses `docker compose up` (space) while hard gate demands literal `docker-compose up`.

## Low Priority Issues
1. README is long and partially contradictory (embedded Postgres mode vs strict Docker-only operational constraints).
2. Architecture/deployment detail is extensive but can obscure operator quick-start essentials.

## Hard Gate Failures
1. **Startup Instructions (literal gate)**
   - Required literal: `docker-compose up`
   - Found: `docker compose up`
   - Result: **FAIL (strict literal check)**
2. **Environment Rules (STRICT)**
   - Disallowed install/setup instructions are present:
     - Node install note in build section
     - `brew install postgresql@16`, `apt-get install -y postgresql-16`
     - manual local DB/bootstrap setup (`createdb`, `createuser`)
   - Result: **FAIL**
3. **Demo Credentials (auth exists)**
   - Auth clearly exists (`/api/auth/*`, admin role usage).
   - README provides admin defaults only; does not provide credentials for all roles.
   - Result: **FAIL**
4. **Verification Method**
   - No explicit minimal “system works” verification flow covering standard web user journey end-to-end.
   - Result: **FAIL**

## README Verdict
**FAIL**

## README Evidence
- `README.md` sections:
  - Deployment requirements/build/start (`java -jar`, host installs)
  - Docker compose section (`docker compose up`)
  - Configuration section (auth env vars)
  - Backup/restore curl example

---

## Final Verdicts
- **Test Coverage Audit Verdict:** **PARTIAL PASS** (strong overall, critical endpoint-level gaps remain).
- **README Audit Verdict:** **FAIL** (hard-gate violations present).
