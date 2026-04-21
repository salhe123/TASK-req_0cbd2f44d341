import { Component, OnInit } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { AdminUser, Assignment, UsersAdminService } from '../../services/users-admin.service';
import { Project, ProjectsService } from '../../services/projects.service';

@Component({
  selector: 'app-project-assignments',
  template: `
    <section class="assignments">
      <h2 *ngIf="project">Assignments — {{ project.name }}</h2>
      <div *ngIf="state === 'loading'" data-testid="assignments-loading">Loading…</div>
      <div *ngIf="state === 'error'" data-testid="assignments-error">
        Unable to load assignments.
      </div>
      <div *ngIf="state === 'ok'">
        <table data-testid="assignments-table">
          <thead><tr><th>User</th><th>Role</th><th>Actions</th></tr></thead>
          <tbody>
            <tr *ngFor="let a of assignments" [attr.data-user-id]="a.userId">
              <td>{{ a.username }}</td>
              <td>{{ a.role }}</td>
              <td>
                <button type="button" class="small btn-danger"
                        (click)="unassign(a)">Remove</button>
              </td>
            </tr>
            <tr *ngIf="assignments.length === 0">
              <td colspan="3" data-testid="assignments-empty">No users assigned yet.</td>
            </tr>
          </tbody>
        </table>

        <form class="assign-form" (submit)="assign($event)">
          <select [(ngModel)]="pickedUserId" name="userId">
            <option value="">— choose a viewer —</option>
            <option *ngFor="let u of assignableUsers()" [value]="u.id">
              {{ u.username }} ({{ u.role }})
            </option>
          </select>
          <button type="submit" [disabled]="!pickedUserId">Assign</button>
          <p *ngIf="error" class="error">{{ error }}</p>
        </form>
      </div>
    </section>
  `,
  styles: [`
    .assignments { padding: 1rem; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th, td { text-align: left; padding: 4px 8px; border-bottom: 1px solid #333; }
    .assign-form { margin-top: 0.75rem; display: flex; gap: 6px; align-items: center; }
    .assign-form select { padding: 4px 8px; background: #1a1a1a; border: 1px solid #444; color: inherit; }
    .small { padding: 2px 6px; font-size: 11px; }
    .btn-danger { background: #8b1a1a; color: #fff; border: none; border-radius: 2px; cursor: pointer; }
    .error { color: #ff6b6b; font-size: 12px; }
  `]
})
export class ProjectAssignmentsComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  project: Project | null = null;
  assignments: Assignment[] = [];
  users: AdminUser[] = [];
  pickedUserId = '';
  error: string | null = null;
  private projectId = '';

  constructor(
    private readonly route: ActivatedRoute,
    private readonly service: UsersAdminService,
    private readonly projects: ProjectsService
  ) {}

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('projectId');
    if (!id) { this.state = 'error'; return; }
    this.projectId = id;
    this.load();
  }

  private load(): void {
    this.state = 'loading';
    this.projects.get(this.projectId).subscribe({
      next: p => (this.project = p),
      error: () => {}
    });
    this.service.list().subscribe({
      next: users => {
        this.users = users;
        this.service.listAssignments(this.projectId).subscribe({
          next: a => { this.assignments = a; this.state = 'ok'; },
          error: () => (this.state = 'error')
        });
      },
      error: () => (this.state = 'error')
    });
  }

  assignableUsers(): AdminUser[] {
    // Admins already have every-project access; only VIEWER users can be
    // assigned to projects (server enforces the same rule, this just avoids
    // offering options the backend will reject).
    const assigned = new Set(this.assignments.map(a => a.userId));
    return this.users.filter(u => !assigned.has(u.id) && u.active && u.role === 'VIEWER');
  }

  assign(event: Event): void {
    event.preventDefault();
    if (!this.pickedUserId) return;
    this.error = null;
    this.service.assign(this.projectId, this.pickedUserId, this.csrf()).subscribe({
      next: () => { this.pickedUserId = ''; this.load(); },
      error: (e: HttpErrorResponse) => (this.error = e.error?.message ?? 'Assign failed.')
    });
  }

  unassign(a: Assignment): void {
    if (!confirm(`Remove ${a.username} from this project?`)) return;
    this.service.unassign(this.projectId, a.userId, this.csrf()).subscribe({
      next: () => (this.assignments = this.assignments.filter(x => x.userId !== a.userId)),
      error: (e: HttpErrorResponse) => (this.error = e.error?.message ?? 'Unassign failed.')
    });
  }

  private csrf(): string {
    const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }
}
