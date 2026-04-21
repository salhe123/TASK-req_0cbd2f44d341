import { Component, OnInit } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { CompareResult, Revision, RevisionsService } from '../../services/revisions.service';
import { DrawingService } from '../../services/drawing.service';

type PaneState = 'loading' | 'ok' | 'error';

interface Pane {
  revision: Revision;
  fileUrl: string | null;
  state: PaneState;
}

@Component({
  selector: 'app-revision-compare',
  template: `
    <section class="compare">
      <div class="header">
        <h2>Revision compare</h2>
        <label class="inline">
          <input type="checkbox" [(ngModel)]="syncScroll" name="syncScroll"
                 data-testid="compare-sync"/>
          Synchronised scroll / zoom
        </label>
      </div>
      <div *ngIf="state === 'loading'" data-testid="compare-loading">Loading…</div>
      <div *ngIf="state === 'error'"   data-testid="compare-error">
        Unable to compare these revisions.
      </div>
      <div *ngIf="state === 'ok' && result as r" class="pane-grid">
        <article class="pane" data-testid="compare-left">
          <header>
            <h3>Left — Rev {{ r.left.revisionNumber }}</h3>
            <dl>
              <dt>Status</dt><dd data-testid="left-status">{{ r.left.status }}</dd>
              <dt>Uploaded</dt><dd data-testid="left-uploaded">{{ r.left.uploadedAtFormatted || r.left.uploadedAt }}</dd>
              <dt>Sha256</dt><dd class="sha">{{ r.left.fileSha256 }}</dd>
            </dl>
          </header>
          <div class="drawing-pane" data-testid="compare-left-drawing"
               [class.loading]="leftPane.state === 'loading'"
               [class.error]="leftPane.state === 'error'"
               (scroll)="onScroll('left', $event)"
               #leftScroll>
            <img *ngIf="leftPane.state === 'ok' && leftPane.fileUrl"
                 [src]="leftPane.fileUrl"
                 [style.transform]="'scale(' + zoom + ')'"
                 class="svg-host"
                 data-testid="compare-left-svg"
                 (error)="leftPane.state = 'error'"
                 [alt]="'Drawing revision ' + r.left.revisionNumber"/>
            <span *ngIf="leftPane.state === 'loading'" class="pane-placeholder">
              Loading drawing…
            </span>
            <span *ngIf="leftPane.state === 'error'" class="pane-placeholder">
              Could not load Rev {{ r.left.revisionNumber }}
            </span>
          </div>
        </article>
        <article class="pane" data-testid="compare-right">
          <header>
            <h3>Right — Rev {{ r.right.revisionNumber }}</h3>
            <dl>
              <dt>Status</dt><dd data-testid="right-status">{{ r.right.status }}</dd>
              <dt>Uploaded</dt><dd data-testid="right-uploaded">{{ r.right.uploadedAtFormatted || r.right.uploadedAt }}</dd>
              <dt>Sha256</dt><dd class="sha">{{ r.right.fileSha256 }}</dd>
            </dl>
          </header>
          <div class="drawing-pane" data-testid="compare-right-drawing"
               [class.loading]="rightPane.state === 'loading'"
               [class.error]="rightPane.state === 'error'"
               (scroll)="onScroll('right', $event)"
               #rightScroll>
            <img *ngIf="rightPane.state === 'ok' && rightPane.fileUrl"
                 [src]="rightPane.fileUrl"
                 [style.transform]="'scale(' + zoom + ')'"
                 class="svg-host"
                 data-testid="compare-right-svg"
                 (error)="rightPane.state = 'error'"
                 [alt]="'Drawing revision ' + r.right.revisionNumber"/>
            <span *ngIf="rightPane.state === 'loading'" class="pane-placeholder">
              Loading drawing…
            </span>
            <span *ngIf="rightPane.state === 'error'" class="pane-placeholder">
              Could not load Rev {{ r.right.revisionNumber }}
            </span>
          </div>
        </article>
      </div>

      <div *ngIf="state === 'ok'" class="zoom-row">
        <button type="button" (click)="zoomOut()" data-testid="compare-zoom-out">-</button>
        <span data-testid="compare-zoom">{{ (zoom * 100).toFixed(0) }}%</span>
        <button type="button" (click)="zoomIn()" data-testid="compare-zoom-in">+</button>
        <button type="button" (click)="resetZoom()">Reset</button>
      </div>
    </section>
  `,
  styles: [`
    .compare { padding: 1rem; display: flex; flex-direction: column; gap: 0.75rem; }
    .header { display: flex; justify-content: space-between; align-items: center; }
    .inline { display: flex; gap: 4px; align-items: center; font-size: 12px; }
    .pane-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; }
    .pane { background: #252525; border: 1px solid #333; padding: 0.75rem;
            display: flex; flex-direction: column; gap: 0.5rem; }
    .pane h3 { margin: 0 0 0.25rem; font-size: 13px; }
    .pane dl { display: grid; grid-template-columns: auto 1fr; gap: 2px 8px;
               margin: 0; font-size: 12px; }
    .pane dt { color: #9c9c9c; font-size: 11px; }
    .pane dd { margin: 0; font-variant-numeric: tabular-nums; }
    .sha { font-family: ui-monospace, SFMono-Regular, monospace; font-size: 10px; word-break: break-all; }
    .drawing-pane { position: relative; height: 520px; overflow: auto; background: #1a1a1a;
                    border: 1px solid #333; }
    .drawing-pane.loading, .drawing-pane.error { display: flex; align-items: center; justify-content: center; }
    .svg-host { transform-origin: 0 0; padding: 8px; }
    .svg-host :global(svg) { display: block; background: #fff; }
    .pane-placeholder { color: #9c9c9c; font-size: 12px; position: absolute; inset: 0;
                        display: flex; align-items: center; justify-content: center; }
    .zoom-row { display: flex; gap: 6px; align-items: center; font-size: 12px; }
    .zoom-row button { padding: 2px 10px; background: #3a3a3a; color: #eee; border: 1px solid #555;
                       border-radius: 2px; cursor: pointer; }
  `]
})
export class RevisionCompareComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  result: CompareResult | null = null;
  leftPane: Pane = { revision: null!, fileUrl: null, state: 'loading' };
  rightPane: Pane = { revision: null!, fileUrl: null, state: 'loading' };

  zoom = 1;
  syncScroll = true;
  private drawingId: string | null = null;
  private suspendSync = false;

  constructor(
    private readonly route: ActivatedRoute,
    private readonly revisionsService: RevisionsService,
    private readonly drawingService: DrawingService,
    private readonly http: HttpClient
  ) {}

  ngOnInit(): void {
    this.drawingId = this.route.snapshot.paramMap.get('drawingId');
    const left = this.route.snapshot.queryParamMap.get('left');
    const right = this.route.snapshot.queryParamMap.get('right');
    if (!this.drawingId || !left || !right) {
      this.state = 'error';
      return;
    }
    this.revisionsService.compare(this.drawingId, left, right).subscribe({
      next: r => {
        this.result = r;
        this.state = 'ok';
        // Render via <img [src]=fileUrl>: browsers never execute active
        // content (scripts / event handlers) in SVGs loaded as images, so
        // we don't need a client-side sanitizer bypass. The backend also
        // sanitizes at import (SvgSanitizer), giving us defence in depth.
        this.leftPane = { revision: r.left, fileUrl: r.left.fileUrl, state: 'ok' };
        this.rightPane = { revision: r.right, fileUrl: r.right.fileUrl, state: 'ok' };
      },
      error: () => (this.state = 'error')
    });
  }

  zoomIn(): void { this.zoom = Math.min(4, +(this.zoom + 0.1).toFixed(2)); }
  zoomOut(): void { this.zoom = Math.max(0.25, +(this.zoom - 0.1).toFixed(2)); }
  resetZoom(): void { this.zoom = 1; }

  onScroll(side: 'left' | 'right', evt: Event): void {
    if (!this.syncScroll || this.suspendSync) return;
    const src = evt.target as HTMLElement;
    const dst = document.querySelector(
      side === 'left' ? '[data-testid="compare-right-drawing"]' : '[data-testid="compare-left-drawing"]'
    ) as HTMLElement | null;
    if (!dst) return;
    this.suspendSync = true;
    dst.scrollTop = src.scrollTop;
    dst.scrollLeft = src.scrollLeft;
    // Release on next frame so the mirrored scroll event doesn't re-trigger.
    requestAnimationFrame(() => (this.suspendSync = false));
  }
}
