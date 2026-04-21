import { Component, OnInit } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute } from '@angular/router';
import { Project, ProjectsService } from '../../services/projects.service';

type ImportStatus =
  'ACCEPTED' | 'DUPLICATE_REVISION' | 'INVALID_FORMAT' | 'REVISION_LIMIT_EXCEEDED' | 'ERROR';

interface FileImportResult {
  filename: string;
  status: ImportStatus;
  drawingId?: string;
  revisionId?: string;
  revisionNumber?: number;
  existingRevisionNumber?: number;
  error?: string;
}

interface BatchImportResponse {
  results: FileImportResult[];
  acceptedCount: number;
  rejectedCount: number;
}

@Component({
  selector: 'app-project-import',
  template: `
    <section class="import">
      <h2 *ngIf="project">Batch import — {{ project.name }}</h2>

      <form (submit)="upload($event)" class="form">
        <input type="file" multiple accept=".dxf,.svg"
               data-testid="import-files"
               (change)="onPick($event)"/>
        <button type="submit" [disabled]="files.length === 0 || uploading"
                data-testid="import-submit">
          {{ uploading ? 'Uploading…' : 'Import ' + files.length + ' file(s)' }}
        </button>
      </form>

      <p *ngIf="error" class="error" data-testid="import-error">{{ error }}</p>

      <section *ngIf="result" class="result" data-testid="import-result">
        <p>
          <strong data-testid="import-accepted">Accepted:</strong> {{ result.acceptedCount }}
          · <strong data-testid="import-rejected">Rejected:</strong> {{ result.rejectedCount }}
          · <strong>Total:</strong> {{ result.results.length }}
        </p>
        <table>
          <thead><tr><th>File</th><th>Status</th><th>Revision</th><th>Detail</th></tr></thead>
          <tbody>
            <tr *ngFor="let r of result.results" [attr.data-status]="r.status">
              <td>{{ r.filename }}</td>
              <td>{{ r.status }}</td>
              <td>{{ revisionCell(r) }}</td>
              <td>{{ r.error || '' }}</td>
            </tr>
          </tbody>
        </table>
      </section>
    </section>
  `,
  styles: [`
    .import { padding: 1rem; }
    .form { display: flex; gap: 8px; align-items: center; }
    .error { color: #ff6b6b; font-size: 12px; }
    table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 0.5rem; }
    th, td { text-align: left; padding: 4px 8px; border-bottom: 1px solid #333; }
  `]
})
export class ProjectImportComponent implements OnInit {

  project: Project | null = null;
  files: File[] = [];
  uploading = false;
  error: string | null = null;
  result: BatchImportResponse | null = null;
  private projectId = '';

  constructor(
    private readonly route: ActivatedRoute,
    private readonly projects: ProjectsService,
    private readonly http: HttpClient
  ) {}

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('projectId');
    if (!id) { this.error = 'No project in URL.'; return; }
    this.projectId = id;
    this.projects.get(id).subscribe({ next: p => (this.project = p), error: () => {} });
  }

  onPick(event: Event): void {
    const list = (event.target as HTMLInputElement).files;
    this.files = list ? Array.from(list) : [];
  }

  upload(event: Event): void {
    event.preventDefault();
    if (this.files.length === 0) return;
    if (this.files.length > 200) {
      this.error = 'Cannot import more than 200 files at once.';
      return;
    }
    this.uploading = true;
    this.error = null;
    this.result = null;
    const form = new FormData();
    this.files.forEach(f => form.append('files', f, f.name));
    this.http.post<BatchImportResponse>(
      `/api/projects/${this.projectId}/drawings:batch-import`,
      form,
      { headers: { 'X-XSRF-TOKEN': this.csrf() } }
    ).subscribe({
      next: r => { this.result = r; this.uploading = false; },
      error: (e: HttpErrorResponse) => {
        this.error = e.error?.message ?? 'Import failed.';
        this.uploading = false;
      }
    });
  }

  revisionCell(r: FileImportResult): string {
    if (r.revisionNumber != null) return 'rev ' + r.revisionNumber;
    if (r.existingRevisionNumber != null) return 'existing rev ' + r.existingRevisionNumber;
    return '—';
  }

  private csrf(): string {
    const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }
}
