import { Component, OnInit } from '@angular/core';
import { AuditLogEntry, AuditQuery, AuditService } from '../../services/audit.service';

@Component({
  selector: 'app-audit-log',
  template: `
    <section class="audit">
      <h2>Audit log</h2>
      <form class="filters" (submit)="apply($event)">
        <label>Action <input type="text" [(ngModel)]="query.action" name="action"
                             data-testid="audit-filter-action" placeholder="e.g. USER_UPDATED"/></label>
        <label>Actor user ID <input type="text" [(ngModel)]="query.actorUserId" name="actor"
                                    data-testid="audit-filter-actor"/></label>
        <label>Project ID <input type="text" [(ngModel)]="query.projectId" name="project"
                                 data-testid="audit-filter-project"/></label>
        <label>From <input type="datetime-local" [(ngModel)]="dateFromLocal" name="dateFrom"/></label>
        <label>To <input type="datetime-local" [(ngModel)]="dateToLocal" name="dateTo"/></label>
        <button type="submit" data-testid="audit-apply">Apply</button>
        <a class="csv" [href]="exportUrl()" target="_blank" rel="noopener">Export CSV</a>
      </form>

      <div *ngIf="state === 'loading'" data-testid="audit-loading">Loading…</div>
      <div *ngIf="state === 'error'" data-testid="audit-error">Unable to load audit log.</div>

      <table *ngIf="state === 'ok'" data-testid="audit-table">
        <thead>
          <tr><th>When</th><th>Actor</th><th>Action</th><th>Resource</th><th>Source IP</th><th>Diff</th></tr>
        </thead>
        <tbody>
          <tr *ngFor="let row of rows" [attr.data-audit-id]="row.id">
            <td class="mono">{{ row.createdAt }}</td>
            <td class="mono">{{ row.actorUserId || '—' }}</td>
            <td>{{ row.action }}</td>
            <td>{{ row.resourceType }}{{ row.resourceId ? ' · ' + row.resourceId : '' }}</td>
            <td>{{ row.sourceIp || '—' }}</td>
            <td class="diff">
              <div *ngIf="row.beforeJson"><small>before</small> {{ row.beforeJson }}</div>
              <div *ngIf="row.afterJson"><small>after</small> {{ row.afterJson }}</div>
            </td>
          </tr>
          <tr *ngIf="rows.length === 0"><td colspan="6" data-testid="audit-empty">No entries match.</td></tr>
        </tbody>
      </table>
      <div class="pager" *ngIf="state === 'ok'">
        <button type="button" (click)="prev()" [disabled]="page <= 0">Prev</button>
        <span>Page {{ page + 1 }}</span>
        <button type="button" (click)="next()" [disabled]="rows.length < size">Next</button>
      </div>
    </section>
  `,
  styles: [`
    .audit { padding: 1rem; }
    .filters { display: flex; gap: 8px; flex-wrap: wrap; align-items: flex-end; margin-bottom: 0.5rem; }
    .filters label { display: flex; flex-direction: column; font-size: 11px; gap: 2px; }
    .filters input { padding: 4px 8px; background: #1a1a1a; border: 1px solid #444; color: inherit; }
    .csv { color: #58a6ff; font-size: 12px; margin-left: 0.5rem; }
    table { width: 100%; border-collapse: collapse; font-size: 12px; }
    th, td { text-align: left; padding: 4px 8px; border-bottom: 1px solid #333; vertical-align: top; }
    .mono { font-family: ui-monospace, SFMono-Regular, monospace; font-size: 11px; }
    .diff { font-family: ui-monospace, monospace; font-size: 11px; word-break: break-all; }
    .diff small { color: #9c9c9c; margin-right: 4px; }
    .pager { display: flex; gap: 8px; align-items: center; margin-top: 0.5rem; font-size: 12px; }
  `]
})
export class AuditLogComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  rows: AuditLogEntry[] = [];
  query: AuditQuery = {};
  dateFromLocal = '';
  dateToLocal = '';
  page = 0;
  size = 50;

  constructor(private readonly service: AuditService) {}

  ngOnInit(): void { this.fetch(); }

  apply(event: Event): void {
    event.preventDefault();
    this.page = 0;
    this.fetch();
  }

  next(): void { this.page += 1; this.fetch(); }
  prev(): void { if (this.page > 0) { this.page -= 1; this.fetch(); } }

  private fetch(): void {
    this.state = 'loading';
    const params: AuditQuery = { ...this.query, page: this.page, size: this.size };
    if (this.dateFromLocal) params.dateFrom = new Date(this.dateFromLocal).toISOString();
    if (this.dateToLocal) params.dateTo = new Date(this.dateToLocal).toISOString();
    this.service.list(params).subscribe({
      next: r => { this.rows = r.results; this.state = 'ok'; },
      error: () => (this.state = 'error')
    });
  }

  exportUrl(): string {
    const parts: string[] = [];
    Object.entries(this.query).forEach(([k, v]) => {
      if (v) parts.push(`${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`);
    });
    if (this.dateFromLocal) parts.push(`dateFrom=${encodeURIComponent(new Date(this.dateFromLocal).toISOString())}`);
    if (this.dateToLocal) parts.push(`dateTo=${encodeURIComponent(new Date(this.dateToLocal).toISOString())}`);
    return '/api/admin/audit/logs/export' + (parts.length ? '?' + parts.join('&') : '');
  }
}
