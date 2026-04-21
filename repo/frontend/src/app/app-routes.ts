import { inject } from '@angular/core';
import { Router, Routes, CanActivateFn } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from './services/auth.service';
import { LoginComponent } from './views/login/login.component';
import { ProjectsListComponent } from './views/projects-list/projects-list.component';
import { DrawingViewerComponent } from './views/drawing-viewer/drawing-viewer.component';
import { RevisionCompareComponent } from './views/revision-compare/revision-compare.component';
import { UsersAdminComponent } from './views/users-admin/users-admin.component';
import { ProjectAssignmentsComponent } from './views/project-assignments/project-assignments.component';
import { AuditLogComponent } from './views/audit-log/audit-log.component';
import { ProjectImportComponent } from './views/project-import/project-import.component';
import { SearchComponent } from './views/search/search.component';
import { AdminDashboardComponent } from './views/admin-dashboard/admin-dashboard.component';

/**
 * Route guard: if the caller already has a cached session, or the server
 * confirms one via /api/auth/session, allow. Otherwise redirect to /login.
 */
export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (auth.snapshot()) return true;
  const session = await firstValueFrom(auth.refreshSession());
  if (session) return true;
  return router.parseUrl('/login');
};

export const adminGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  let session = auth.snapshot();
  if (!session) session = await firstValueFrom(auth.refreshSession());
  if (!session) return router.parseUrl('/login');
  return session.role === 'ADMIN' ? true : router.parseUrl('/projects');
};

/**
 * Role-based landing router. Admins land on /admin (governance dashboard),
 * viewers on /projects (field workspace). Deep links still work for both.
 */
const roleLandingGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  let session = auth.snapshot();
  if (!session) session = await firstValueFrom(auth.refreshSession());
  if (!session) return router.parseUrl('/login');
  return session.role === 'ADMIN'
    ? router.parseUrl('/admin')
    : router.parseUrl('/projects');
};

export const APP_ROUTES: Routes = [
  { path: '', pathMatch: 'full', canActivate: [roleLandingGuard], children: [] },
  { path: 'login', component: LoginComponent },
  { path: 'admin', component: AdminDashboardComponent, canActivate: [adminGuard] },
  { path: 'projects', component: ProjectsListComponent, canActivate: [authGuard] },
  { path: 'search', component: SearchComponent, canActivate: [authGuard] },
  {
    path: 'projects/:projectId/drawings/:drawingId/compare',
    component: RevisionCompareComponent, canActivate: [authGuard]
  },
  {
    path: 'projects/:projectId/drawings/:drawingId',
    component: DrawingViewerComponent, canActivate: [authGuard]
  },
  {
    path: 'admin/users',
    component: UsersAdminComponent, canActivate: [adminGuard]
  },
  {
    path: 'admin/projects/:projectId/assignments',
    component: ProjectAssignmentsComponent, canActivate: [adminGuard]
  },
  {
    path: 'admin/projects/:projectId/import',
    component: ProjectImportComponent, canActivate: [adminGuard]
  },
  {
    path: 'admin/audit',
    component: AuditLogComponent, canActivate: [adminGuard]
  },
  { path: '**', redirectTo: 'projects' }
];
