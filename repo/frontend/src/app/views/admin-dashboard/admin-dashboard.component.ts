import { Component, OnInit } from '@angular/core';
import { Project, ProjectsService } from '../../services/projects.service';
import { AdminUser, UsersAdminService } from '../../services/users-admin.service';
import { AuditService } from '../../services/audit.service';

@Component({
  selector: 'app-admin-dashboard',
  template: `
    <section class="admin-dash" data-testid="admin-dashboard">
      <header class="dash-header">
        <h2>Administrator dashboard</h2>
        <p class="lead">
          Governance surface — user accounts, project assignments, batch imports,
          and audit log. The field-viewer workspace lives at
          <a routerLink="/projects">/projects</a>.
        </p>
      </header>

      <div class="summary" data-testid="admin-dashboard-summary">
        <div class="tile" data-testid="tile-projects">
          <span class="metric">{{ projectCount }}</span>
          <span class="label">Projects</span>
        </div>
        <div class="tile" data-testid="tile-users">
          <span class="metric">{{ userCount }}</span>
          <span class="label">User accounts</span>
        </div>
        <div class="tile" data-testid="tile-locked-users">
          <span class="metric">{{ lockedUserCount }}</span>
          <span class="label">Locked out</span>
        </div>
        <div class="tile" data-testid="tile-recent-audit">
          <span class="metric">{{ recentAuditCount }}</span>
          <span class="label">Audit events (24h)</span>
        </div>
      </div>

      <nav class="actions">
        <a class="action" routerLink="/admin/users" data-testid="goto-users">Users & access</a>
        <a class="action" routerLink="/admin/audit" data-testid="goto-audit">Audit log</a>
        <a class="action" routerLink="/projects" data-testid="goto-projects">Projects & sheets</a>
        <a class="action" routerLink="/search" data-testid="goto-search">Search</a>
      </nav>

      <section class="project-shortcuts" *ngIf="projects.length > 0">
        <h3>Project shortcuts</h3>
        <ul>
          <li *ngFor="let p of projects.slice(0, 6)" [attr.data-project-id]="p.id">
            <strong>{{ p.name }}</strong>
            <span class="unit">{{ p.defaultUnit }}</span>
            <a [routerLink]="['/admin/projects', p.id, 'import']">Import…</a>
            <a [routerLink]="['/admin/projects', p.id, 'assignments']">Assignments…</a>
          </li>
        </ul>
      </section>

      <p *ngIf="state === 'error'" data-testid="admin-dashboard-error" class="error">
        Could not load all dashboard tiles. Admin APIs remain reachable via the
        direct links above.
      </p>
    </section>
  `,
  styles: [`
    .admin-dash { padding: 1rem; display: flex; flex-direction: column; gap: 1rem; }
    .dash-header h2 { margin: 0 0 4px; }
    .lead { color: #9c9c9c; font-size: 12px; margin: 0; }
    .lead a { color: #58a6ff; text-decoration: none; }
    .summary { display: grid; grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
               gap: 0.5rem; }
    .tile { background: #252525; border: 1px solid #333; padding: 0.75rem; border-radius: 3px;
            display: flex; flex-direction: column; }
    .tile .metric { font-size: 22px; font-weight: 600; font-variant-numeric: tabular-nums; }
    .tile .label { font-size: 11px; color: #9c9c9c; text-transform: uppercase; letter-spacing: 0.05em; }
    .actions { display: flex; gap: 8px; flex-wrap: wrap; }
    .actions .action { padding: 6px 12px; background: #1a6fa0; color: #fff; border-radius: 2px;
                       text-decoration: none; font-size: 13px; }
    .actions .action:hover { background: #2283c0; }
    .project-shortcuts h3 { margin: 0 0 0.25rem; font-size: 13px; }
    .project-shortcuts ul { list-style: none; padding: 0; margin: 0; display: flex;
                            flex-direction: column; gap: 4px; }
    .project-shortcuts li { display: flex; gap: 8px; align-items: center;
                            padding: 4px 8px; background: #1a1a1a;
                            border: 1px solid #333; border-radius: 2px; font-size: 12px; }
    .project-shortcuts a { color: #58a6ff; text-decoration: none; font-size: 11px; }
    .project-shortcuts .unit { color: #9c9c9c; font-size: 10px; }
    .error { color: #ff6b6b; font-size: 12px; }
  `]
})
export class AdminDashboardComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  projects: Project[] = [];
  users: AdminUser[] = [];
  recentAuditCount = 0;

  constructor(
    private readonly projectsService: ProjectsService,
    private readonly usersService: UsersAdminService,
    private readonly auditService: AuditService
  ) {}

  ngOnInit(): void {
    let partialFailure = false;

    this.projectsService.list().subscribe({
      next: p => (this.projects = p),
      error: () => (partialFailure = true)
    });
    this.usersService.list().subscribe({
      next: u => (this.users = u),
      error: () => (partialFailure = true)
    });

    // Rolling 24-hour audit window — used to surface whether governance
    // activity has recently occurred without re-implementing pagination.
    const dateFrom = new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString();
    this.auditService.list({ dateFrom, size: 500 }).subscribe({
      next: page => {
        this.recentAuditCount = page.results.length;
        this.state = partialFailure ? 'error' : 'ok';
      },
      error: () => (this.state = 'error')
    });
  }

  get projectCount(): number { return this.projects.length; }
  get userCount(): number { return this.users.length; }
  get lockedUserCount(): number { return this.users.filter(u => u.locked).length; }
}
