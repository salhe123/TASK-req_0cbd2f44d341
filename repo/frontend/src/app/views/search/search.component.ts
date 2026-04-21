import { Component } from '@angular/core';
import { SearchHit, SearchService } from '../../services/search.service';

@Component({
  selector: 'app-search',
  template: `
    <section class="search">
      <h2>Search</h2>
      <form (submit)="run($event)" class="form">
        <input type="search" [(ngModel)]="q" name="q" required minlength="2"
               data-testid="search-input"
               placeholder="Search drawings and markups"/>
        <select [(ngModel)]="scope" name="scope" data-testid="search-scope">
          <option value="">All</option>
          <option value="drawings">Drawings only</option>
          <option value="markups">Markups only</option>
        </select>
        <input type="text" [(ngModel)]="projectId" name="projectId"
               data-testid="search-project" placeholder="Project ID (optional)"/>
        <button type="submit" [disabled]="!q || q.length < 2"
                data-testid="search-submit">Search</button>
      </form>

      <div *ngIf="state === 'loading'" data-testid="search-loading">Searching…</div>
      <div *ngIf="state === 'error'" data-testid="search-error">Search failed.</div>

      <ul *ngIf="state === 'ok'" data-testid="search-results">
        <li *ngFor="let h of hits" [attr.data-hit-id]="h.id"
            [attr.data-hit-type]="h.type" class="hit">
          <div class="type">{{ h.type }}</div>
          <a *ngIf="h.type === 'Drawing'"
             [routerLink]="['/projects', h.projectId, 'drawings', h.id]">{{ h.title }}</a>
          <span *ngIf="h.type !== 'Drawing'" class="title">{{ h.title }}</span>
          <p class="snippet">{{ h.snippet }}</p>
        </li>
        <li *ngIf="hits.length === 0" data-testid="search-empty">No matches.</li>
      </ul>
    </section>
  `,
  styles: [`
    .search { padding: 1rem; }
    .form { display: flex; gap: 8px; flex-wrap: wrap; }
    .form input, .form select { padding: 4px 8px; background: #1a1a1a; border: 1px solid #444; color: inherit; }
    ul { list-style: none; padding: 0; margin: 0.5rem 0; }
    .hit { padding: 6px 0; border-bottom: 1px solid #333; }
    .type { font-size: 10px; color: #9c9c9c; text-transform: uppercase; letter-spacing: 0.05em; }
    .title { color: #eee; }
    .hit a { color: #58a6ff; text-decoration: none; }
    .hit a:hover { text-decoration: underline; }
    .snippet { font-size: 12px; color: #bbb; margin: 2px 0 0; }
  `]
})
export class SearchComponent {

  state: 'idle' | 'loading' | 'ok' | 'error' = 'idle';
  q = '';
  scope = '';
  projectId = '';
  hits: SearchHit[] = [];

  constructor(private readonly service: SearchService) {}

  run(event: Event): void {
    event.preventDefault();
    if (!this.q || this.q.length < 2) return;
    this.state = 'loading';
    this.service.search(this.q, this.projectId || undefined, this.scope || undefined).subscribe({
      next: r => { this.hits = r.hits; this.state = 'ok'; },
      error: () => (this.state = 'error')
    });
  }
}
