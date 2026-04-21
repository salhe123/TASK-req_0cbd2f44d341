import { Component, OnInit } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { Project, ProjectsService } from '../../services/projects.service';
import { AuthService } from '../../services/auth.service';

interface Drawing {
  id: string;
  sheetNumber: string;
  title: string;
  discipline?: string;
  sheetSize?: string;
  latestRevisionId?: string;
  latestRevisionNumber?: number;
  thumbnailUrl?: string;
  fileUrl?: string;
}

@Component({
  selector: 'app-projects-list',
  template: `
    <section class="projects">
      <div class="header-row">
        <h2>Projects</h2>
        <div class="actions" *ngIf="isAdmin">
          <button type="button" class="btn-primary" (click)="showCreate = !showCreate">
            {{ showCreate ? 'Cancel' : '+ New Project' }}
          </button>
        </div>
      </div>

      <form *ngIf="isAdmin && showCreate" class="create-form" (submit)="createProject($event)">
        <input type="text" [(ngModel)]="newName" name="name" placeholder="Project name" required/>
        <input type="text" [(ngModel)]="newDesc" name="description" placeholder="Description"/>
        <select [(ngModel)]="newUnit" name="unit">
          <option value="FEET_INCHES">Feet / Inches</option>
          <option value="METRIC_MM">Metric (mm)</option>
          <option value="METRIC_M">Metric (m)</option>
          <option value="UNITLESS">Unitless</option>
        </select>
        <label class="inline">
          <input type="checkbox" [(ngModel)]="newRetentionEnabled" name="retEnabled"
                 data-testid="create-retention-enabled"/> Retention
        </label>
        <label class="inline">
          Days
          <input type="number" [(ngModel)]="newRetentionDays" name="retDays"
                 min="30" max="3650" step="1"
                 data-testid="create-retention-days"/>
        </label>
        <button type="submit" [disabled]="!newName">Create</button>
        <p *ngIf="createError" class="error">{{ createError }}</p>
      </form>

      <div *ngIf="state === 'loading'" data-testid="projects-loading">Loading…</div>
      <div *ngIf="state === 'unauthenticated'" data-testid="projects-auth-error">
        Your session has expired. Please sign in again.
      </div>
      <div *ngIf="state === 'error'" data-testid="projects-error">
        Unable to load projects. Please try again.
      </div>
      <p *ngIf="state === 'ok' && projects.length === 0" data-testid="projects-empty">
        No projects are assigned to your account yet.
      </p>
      <ul *ngIf="state === 'ok' && projects.length > 0" data-testid="projects-list">
        <li *ngFor="let project of projects"
            [attr.data-project-id]="project.id"
            class="project-item">
          <div class="project-header">
            <strong>{{ project.name }}</strong>
            <span class="unit">{{ project.defaultUnit }}</span>
            <span class="admin-links" *ngIf="isAdmin">
              <a [routerLink]="['/admin/projects', project.id, 'import']"
                 [attr.data-testid]="'project-import-' + project.id">Import…</a>
              <a [routerLink]="['/admin/projects', project.id, 'assignments']"
                 [attr.data-testid]="'project-assign-' + project.id">Assignments…</a>
              <button type="button" class="btn-danger small"
                      (click)="deleteProject(project)">Delete</button>
            </span>
          </div>
          <p *ngIf="project.description" class="desc">{{ project.description }}</p>

          <div class="retention-row" *ngIf="isAdmin"
               [attr.data-testid]="'retention-' + project.id">
            <strong class="retention-label">Retention</strong>
            <label class="inline">
              <input type="checkbox" [checked]="project.retentionEnabled"
                     (change)="updateRetention(project, { retentionEnabled: $any($event.target).checked })"
                     [attr.data-testid]="'retention-enabled-' + project.id"/>
              enabled
            </label>
            <label class="inline">
              Days
              <input type="number" min="30" max="3650" step="1"
                     [value]="project.retentionDays"
                     (change)="updateRetention(project, { retentionDays: +$any($event.target).value })"
                     [attr.data-testid]="'retention-days-' + project.id"/>
            </label>
            <span *ngIf="retentionSaveError[project.id]" class="error">
              {{ retentionSaveError[project.id] }}
            </span>
          </div>

          <div class="drawings-section">
            <span class="drawings-label">Sheet index</span>
            <div class="sheet-grid" *ngIf="drawingMap[project.id]?.length"
                 [attr.data-testid]="'sheet-index-' + project.id">
              <a *ngFor="let d of drawingMap[project.id]"
                 [routerLink]="['/projects', project.id, 'drawings', d.id]"
                 class="sheet-card"
                 [attr.data-drawing-id]="d.id">
                <img *ngIf="d.thumbnailUrl" [src]="d.thumbnailUrl"
                     [alt]="'Thumbnail ' + (d.title || d.sheetNumber)"
                     class="sheet-thumb" loading="lazy"/>
                <div *ngIf="!d.thumbnailUrl" class="sheet-thumb placeholder">no preview</div>
                <div class="sheet-caption">
                  <strong>{{ d.sheetNumber }}</strong>
                  <span class="sheet-title">{{ d.title || '—' }}</span>
                  <span *ngIf="d.discipline" class="badge">{{ d.discipline }}</span>
                  <span *ngIf="d.latestRevisionNumber != null" class="rev-tag">
                    rev {{ d.latestRevisionNumber }}
                  </span>
                </div>
              </a>
            </div>
            <p *ngIf="!drawingMap[project.id]?.length" class="no-drawings">No drawings yet.</p>
          </div>
        </li>
      </ul>
    </section>
  `,
  styles: [`
    .projects { padding: 1rem; }
    .header-row { display: flex; justify-content: space-between; align-items: center; }
    .unit { margin-left: 0.5rem; font-size: 11px; color: #9c9c9c; }
    .project-item { border: 1px solid #333; border-radius: 4px; padding: 0.75rem;
                    margin-bottom: 0.75rem; list-style: none; }
    .project-header { display: flex; gap: 0.5rem; align-items: center; }
    .desc { font-size: 12px; color: #9c9c9c; margin: 0.25rem 0; }
    .retention-row { display: flex; gap: 8px; align-items: center; flex-wrap: wrap;
                     margin: 4px 0; font-size: 11px; color: #bbb; }
    .retention-label { color: #9c9c9c; text-transform: uppercase; letter-spacing: 0.05em; }
    .retention-row .inline { display: flex; gap: 4px; align-items: center; }
    .retention-row input[type=number] { width: 70px; padding: 2px 4px;
      background: #1a1a1a; border: 1px solid #444; color: inherit; border-radius: 2px; }
    .create-form .inline { display: flex; gap: 4px; align-items: center; font-size: 11px; }
    .create-form .inline input[type=number] { width: 70px; }
    .drawings-section { margin-top: 0.5rem; }
    .drawings-label { font-size: 11px; color: #9c9c9c; text-transform: uppercase; letter-spacing: 0.05em; }
    .admin-links { display: inline-flex; gap: 8px; margin-left: auto; align-items: center; }
    .admin-links a { color: #58a6ff; font-size: 12px; text-decoration: none; }
    .admin-links a:hover { text-decoration: underline; }
    .sheet-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
                   gap: 8px; margin: 0.25rem 0; }
    .sheet-card { display: flex; flex-direction: column; gap: 4px; padding: 4px;
                  background: #1a1a1a; border: 1px solid #333; border-radius: 3px;
                  color: inherit; text-decoration: none; transition: border-color 0.12s; }
    .sheet-card:hover { border-color: #58a6ff; }
    .sheet-thumb { width: 100%; height: 100px; object-fit: contain; background: #252525;
                   border-radius: 2px; }
    .sheet-thumb.placeholder { display: flex; align-items: center; justify-content: center;
                                color: #666; font-size: 11px; text-transform: uppercase;
                                letter-spacing: 0.05em; }
    .sheet-caption { display: flex; flex-wrap: wrap; gap: 4px; align-items: center; font-size: 11px; }
    .sheet-caption strong { color: #58a6ff; }
    .sheet-title { color: #bbb; }
    .rev-tag { font-size: 10px; color: #9c9c9c; margin-left: auto; }
    .badge { font-size: 10px; padding: 1px 5px; background: #3a3a3a; border-radius: 2px; color: #9c9c9c; }
    .no-drawings { font-size: 12px; color: #666; margin: 0.25rem 0; }
    .create-form { display: flex; gap: 6px; flex-wrap: wrap; align-items: flex-end;
                   background: #252525; padding: 0.75rem; border-radius: 4px; margin-bottom: 1rem; }
    .create-form input, .create-form select { padding: 4px 8px; background: #1a1a1a;
      border: 1px solid #444; color: inherit; border-radius: 2px; }
    .btn-primary { padding: 4px 12px; background: #1a6fa0; color: #fff; border: none;
                   border-radius: 2px; cursor: pointer; }
    .btn-danger { padding: 4px 8px; background: #8b1a1a; color: #fff; border: none;
                  border-radius: 2px; cursor: pointer; }
    .btn-danger.small { font-size: 11px; padding: 2px 6px; }
    .error { color: #ff6b6b; font-size: 12px; margin: 0; }
  `]
})
export class ProjectsListComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' | 'unauthenticated' = 'loading';
  projects: Project[] = [];
  drawingMap: Record<string, Drawing[]> = {};

  isAdmin = false;
  showCreate = false;
  newName = '';
  newDesc = '';
  newUnit = 'FEET_INCHES';
  newRetentionEnabled = true;
  newRetentionDays = 365;
  createError: string | null = null;

  retentionSaveError: Record<string, string | null> = {};

  constructor(
    private readonly projectsService: ProjectsService,
    private readonly authService: AuthService,
    private readonly http: HttpClient,
    private readonly router: Router
  ) {}

  ngOnInit(): void {
    const session = this.authService.snapshot();
    this.isAdmin = session?.role === 'ADMIN';
    this.reload();
  }

  reload(): void {
    this.state = 'loading';
    this.projectsService.list().subscribe({
      next: projects => {
        this.projects = projects;
        this.state = 'ok';
        this.loadDrawings(projects);
      },
      error: (err: HttpErrorResponse) => {
        this.state = err.status === 401 ? 'unauthenticated' : 'error';
      }
    });
  }

  private loadDrawings(projects: Project[]): void {
    for (const p of projects) {
      this.http.get<Drawing[]>(`/api/projects/${p.id}/drawings`).subscribe({
        next: drawings => (this.drawingMap = { ...this.drawingMap, [p.id]: drawings }),
        error: () => (this.drawingMap = { ...this.drawingMap, [p.id]: [] })
      });
    }
  }

  createProject(event: Event): void {
    event.preventDefault();
    if (!this.newName) return;
    this.createError = null;
    const csrf = this.readCsrfCookie();
    this.projectsService.create(
      {
        name: this.newName, description: this.newDesc, defaultUnit: this.newUnit,
        retentionEnabled: this.newRetentionEnabled,
        retentionDays: this.newRetentionDays
      },
      csrf
    ).subscribe({
      next: () => {
        this.showCreate = false;
        this.newName = '';
        this.newDesc = '';
        this.reload();
      },
      error: (err: HttpErrorResponse) => {
        this.createError = err.error?.message ?? 'Failed to create project.';
      }
    });
  }

  updateRetention(project: Project, patch: Partial<Project>): void {
    this.retentionSaveError[project.id] = null;
    this.projectsService.update(project.id, patch, this.readCsrfCookie()).subscribe({
      next: updated => {
        project.retentionEnabled = updated.retentionEnabled;
        project.retentionDays = updated.retentionDays;
      },
      error: (err: HttpErrorResponse) => {
        this.retentionSaveError[project.id] = err.error?.message ?? 'Failed to save retention.';
      }
    });
  }

  deleteProject(project: Project): void {
    if (!confirm(`Delete project "${project.name}"? This cannot be undone.`)) return;
    const csrf = this.readCsrfCookie();
    this.projectsService.remove(project.id, csrf).subscribe({
      next: () => this.reload(),
      error: (err: HttpErrorResponse) => alert(err.error?.message ?? 'Failed to delete project.')
    });
  }

  private readCsrfCookie(): string {
    const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return match ? decodeURIComponent(match[1]) : '';
  }
}
