import { Component, OnInit } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Markup, MarkupsService, CreateMarkupInput } from '../../services/markups.service';
import { Revision, RevisionsService } from '../../services/revisions.service';
import { DrawingService, Layer, MeasureResponse, ViewerState } from '../../services/drawing.service';
import { ViewportState, defaultState } from '../../canvas/viewport-transform';
import { PickMode, Point } from '../../canvas/canvas-viewer.component';

type SketchColor = 'RED' | 'BLUE' | 'GREEN' | 'BLACK';

interface Sheet {
  id: string;
  sheetNumber: string;
  title: string;
  thumbnailUrl?: string;
}

@Component({
  selector: 'app-drawing-viewer',
  template: `
    <section class="viewer">
      <header>
        <h2>Drawing viewer</h2>
        <p data-testid="viewer-drawing-id" *ngIf="drawingId">Drawing: {{ drawingId }}</p>
      </header>

      <div *ngIf="state === 'loading'" data-testid="viewer-loading">Loading revision…</div>
      <div *ngIf="state === 'error'"   data-testid="viewer-error">
        Unable to load this drawing.
      </div>

      <div *ngIf="state === 'ok' && selected as rev" class="rev-shell">
        <div class="rev-meta" data-testid="viewer-revision">
          <span data-testid="rev-number">Rev {{ rev.revisionNumber }}</span>
          <span data-testid="rev-status" class="status">{{ rev.status }}</span>
          <span *ngIf="rev.uploadedAtFormatted" class="uploaded"
                data-testid="rev-uploaded">uploaded {{ rev.uploadedAtFormatted }}</span>
        </div>

        <div class="nav-row">
          <button type="button" data-testid="sheet-prev"
                  (click)="prevSheet()" [disabled]="currentSheetIndex <= 0">
            &#8592; Prev sheet
          </button>
          <select data-testid="sheet-picker"
                  [value]="drawingId"
                  (change)="goToSheet($any($event.target).value)">
            <option *ngFor="let s of sheets" [value]="s.id">
              {{ s.sheetNumber }} — {{ s.title }}
            </option>
          </select>
          <button type="button" data-testid="sheet-next"
                  (click)="nextSheet()"
                  [disabled]="currentSheetIndex >= sheets.length - 1 || currentSheetIndex < 0">
            Next sheet &#8594;
          </button>
          <span class="rev-picker-group">
            <label class="inline" *ngIf="revisions.length > 1">
              <span class="small-label">Rev</span>
              <input type="range" min="0" [max]="revisions.length - 1" step="1"
                     [value]="currentRevisionIndex()"
                     (input)="selectRevisionByIndex($any($event.target).valueAsNumber)"
                     data-testid="rev-slider"
                     class="rev-slider"/>
              <span class="rev-slider-value" data-testid="rev-slider-value">
                #{{ rev.revisionNumber }} of {{ revisions[revisions.length - 1].revisionNumber }}
              </span>
            </label>
            <label class="inline">
              <span class="small-label">Pick</span>
              <select data-testid="rev-picker" [value]="rev.id"
                      (change)="selectRevision($any($event.target).value)">
                <option *ngFor="let r of revisions" [value]="r.id">
                  Rev {{ r.revisionNumber }} ({{ r.status }})
                </option>
              </select>
            </label>
          </span>
        </div>

        <div class="compare-row" *ngIf="revisions.length >= 2">
          <label class="inline">Compare
            <select [(ngModel)]="compareLeftId" name="compareLeft"
                    data-testid="compare-left-picker">
              <option *ngFor="let r of revisions" [value]="r.id">Rev {{ r.revisionNumber }}</option>
            </select>
          </label>
          <span>vs</span>
          <label class="inline">
            <select [(ngModel)]="compareRightId" name="compareRight"
                    data-testid="compare-right-picker">
              <option *ngFor="let r of revisions" [value]="r.id">Rev {{ r.revisionNumber }}</option>
            </select>
          </label>
          <button type="button" (click)="openCompare()"
                  [disabled]="!compareLeftId || !compareRightId || compareLeftId === compareRightId"
                  data-testid="compare-open">
            Compare revisions
          </button>
        </div>

        <div class="tool-row">
          <button type="button" data-testid="tool-pin"
                  [class.active]="pickMode === 'pin'"
                  (click)="setPickMode('pin')">Pin</button>
          <button type="button" data-testid="tool-sketch"
                  [class.active]="pickMode === 'sketch'"
                  (click)="setPickMode('sketch')">Sketch</button>
          <button type="button" data-testid="tool-highlight"
                  [class.active]="pickMode === 'highlight'"
                  (click)="setPickMode('highlight')">Highlight</button>
          <button type="button" data-testid="tool-measure"
                  [class.active]="pickMode === 'measure'"
                  (click)="setPickMode('measure')">Measure</button>
          <button type="button" data-testid="tool-cancel"
                  [disabled]="pickMode === 'none'"
                  (click)="setPickMode('none')">Cancel</button>

          <span class="divider"></span>

          <button type="button" data-testid="markups-toggle"
                  [class.active]="markupsHidden"
                  (click)="toggleMarkupGroup()">
            {{ markupsHidden ? 'Show all markups' : 'Hide all markups' }}
          </button>
          <button type="button" data-testid="markups-export"
                  (click)="exportPng()" [disabled]="exporting">
            {{ exporting ? 'Exporting…' : 'Export PNG' }}
          </button>

          <label class="inline" *ngIf="pickMode === 'sketch' || pickMode === 'highlight'">
            Color
            <select [(ngModel)]="sketchColor" name="sketchColor" data-testid="tool-color">
              <option value="RED">Red</option>
              <option value="BLUE">Blue</option>
              <option value="GREEN">Green</option>
              <option value="BLACK">Black</option>
            </select>
          </label>
          <label class="inline" *ngIf="pickMode === 'sketch'">
            Stroke
            <input type="number" [(ngModel)]="sketchStroke" name="stroke"
                   min="1" max="20" step="1" data-testid="tool-stroke"/>
          </label>
          <span *ngIf="pickMode === 'pin'" class="hint" data-testid="tool-hint">
            Click on the drawing to place a pin at that location.
          </span>
          <span *ngIf="pickMode === 'measure'" class="hint" data-testid="measure-hint">
            Click two points to measure distance.
            <span *ngIf="measurePointA" data-testid="measure-pointA">
              A=({{ measurePointA.x }},{{ measurePointA.y }})
            </span>
          </span>
          <span *ngIf="measureResult" class="measure-result" data-testid="measure-result">
            {{ measureResult.distanceText }} ({{ measureResult.unit }})
          </span>
          <span *ngIf="exportError" class="error" data-testid="export-error">{{ exportError }}</span>
        </div>

        <app-canvas-viewer
          [state]="viewportState"
          [layers]="layers"
          [hiddenLayers]="hiddenLayers"
          [snapEnabled]="snapEnabled"
          [svgContent]="svgContent"
          [pickMode]="pickMode"
          [markups]="markupsHidden ? [] : markups"
          (stateChange)="onViewportChange($event)"
          (hiddenLayersChange)="onHiddenLayersChange($event)"
          (snapEnabledChange)="onSnapChange($event)"
          (pickPoint)="onCanvasPoint($event)"
          (pickRect)="onCanvasRect($event)"
          (pickPath)="onCanvasPath($event)">
        </app-canvas-viewer>

        <section class="markups">
          <h3>Markups</h3>
          <p *ngIf="pendingPin" class="pending" data-testid="pending-pin">
            Pin placed at ({{ pendingPin.x }}, {{ pendingPin.y }}).
            <input type="text" [(ngModel)]="newNote" name="note" maxlength="500"
                   data-testid="pending-note" placeholder="Note (optional)"/>
            <button type="button" data-testid="pending-confirm"
                    (click)="confirmPin()">Save</button>
            <button type="button" (click)="cancelPendingPin()">Cancel</button>
          </p>

          <form *ngIf="pickMode === 'none' && !pendingPin"
                class="add-pin" (submit)="addPinManual($event)" #pinForm>
            <label>x <input type="number" [(ngModel)]="newX" name="x"
                            data-testid="markup-input-x" required/></label>
            <label>y <input type="number" [(ngModel)]="newY" name="y"
                            data-testid="markup-input-y" required/></label>
            <label>note <input type="text" [(ngModel)]="newNote" name="note"
                                data-testid="markup-input-note" maxlength="500"/></label>
            <button type="submit" data-testid="markup-add"
                    [disabled]="adding || newX == null || newY == null">
              {{ adding ? 'Adding…' : 'Add pin' }}
            </button>
          </form>
          <p *ngIf="markupError" data-testid="markup-error" role="alert" class="error">
            {{ markupError }}
          </p>

          <ul data-testid="markup-list">
            <li *ngFor="let m of markups"
                [attr.data-markup-id]="m.id"
                class="markup-{{ m.type.toLowerCase() }}">
              <strong>{{ m.type }}</strong>
              <span class="color">[{{ m.color }}]</span>
              <span class="note" *ngIf="m.noteText">{{ m.noteText }}</span>
              <span class="coord" *ngIf="m.geometry?.x != null && m.type === 'PIN'">
                ({{ m.geometry.x }}, {{ m.geometry.y }})
              </span>
              <span class="coord" *ngIf="m.type === 'HIGHLIGHT_RECT'">
                {{ m.geometry.width }}×{{ m.geometry.height }} &#64; ({{ m.geometry.x }}, {{ m.geometry.y }})
              </span>
              <span class="coord" *ngIf="m.type === 'SKETCH'">
                {{ m.geometry.points?.length }} pts
              </span>
              <button type="button" data-testid="markup-delete"
                      (click)="removeMarkup(m)">Delete</button>
            </li>
          </ul>
          <p *ngIf="state === 'ok' && markups.length === 0" data-testid="markup-empty">
            No markups yet. Add one above.
          </p>
        </section>
      </div>
    </section>
  `,
  styles: [`
    .viewer { padding: 1rem; }
    .rev-shell { display: grid; gap: 0.75rem; }
    .rev-meta { display: flex; gap: 0.75rem; align-items: center; }
    .status { font-size: 11px; padding: 2px 6px; background: #3a3a3a; border-radius: 2px; }
    .uploaded { font-size: 11px; color: #9c9c9c; }
    .nav-row { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .nav-row button { padding: 2px 8px; background: #3a3a3a; color: inherit;
                      border: 1px solid #555; border-radius: 2px; }
    .nav-row .rev-picker-group { margin-left: auto; display: flex; gap: 12px; align-items: center; }
    .nav-row .small-label { font-size: 10px; color: #9c9c9c; text-transform: uppercase; letter-spacing: 0.05em; }
    .rev-slider { width: 160px; accent-color: #58a6ff; }
    .rev-slider-value { font-variant-numeric: tabular-nums; font-size: 11px; color: #bbb; }
    .compare-row { display: flex; gap: 6px; align-items: center; font-size: 12px;
                   background: #252525; padding: 6px 8px; border-radius: 2px; }
    .compare-row select { padding: 2px 6px; background: #1a1a1a; border: 1px solid #444;
                          color: inherit; border-radius: 2px; }
    .compare-row button { padding: 4px 10px; background: #1a6fa0; color: #fff; border: none;
                          border-radius: 2px; cursor: pointer; }
    .compare-row button:disabled { background: #3a3a3a; cursor: default; }
    .tool-row { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .tool-row button { padding: 4px 10px; background: #3a3a3a; color: inherit;
                       border: 1px solid #555; border-radius: 2px; cursor: pointer; }
    .tool-row button.active { background: #1a6fa0; border-color: #58a6ff; }
    .tool-row .divider { width: 1px; height: 20px; background: #444; margin: 0 4px; }
    .tool-row .inline, .nav-row .inline { display: flex; gap: 4px; align-items: center; font-size: 11px; }
    .tool-row input[type=number] { width: 60px; }
    .tool-row .hint { font-size: 11px; color: #9c9c9c; }
    .tool-row .measure-result { font-size: 13px; background: #1a4a1a; padding: 2px 8px; border-radius: 2px; }
    .markups { border-top: 1px solid #333; padding-top: 0.75rem; }
    .pending { background: #25371f; border: 1px solid #2e4a26; padding: 6px 8px; border-radius: 2px;
               display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .add-pin { display: flex; gap: 6px; align-items: flex-end; flex-wrap: wrap; }
    .add-pin label { display: flex; flex-direction: column; font-size: 11px; }
    .add-pin input { width: 100px; }
    .markups ul { list-style: none; padding: 0; margin: 0.5rem 0; }
    .markups li { display: flex; gap: 6px; align-items: center; padding: 2px 0; }
    .color { font-size: 10px; color: #9c9c9c; }
    .coord { font-variant-numeric: tabular-nums; color: #9c9c9c; font-size: 11px; }
    .error { color: #ff6b6b; font-size: 12px; }
  `]
})
export class DrawingViewerComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  projectId: string | null = null;
  drawingId: string | null = null;
  revisions: Revision[] = [];
  selected: Revision | null = null;
  markups: Markup[] = [];

  sheets: Sheet[] = [];
  currentSheetIndex = -1;

  viewportState: ViewportState = defaultState();
  layers: Layer[] = [];
  hiddenLayers: string[] = [];
  snapEnabled = false;
  svgContent: string | null = null;

  pickMode: PickMode = 'none';
  sketchColor: SketchColor = 'RED';
  sketchStroke = 2;
  pendingPin: Point | null = null;
  measurePointA: Point | null = null;
  measureResult: MeasureResponse | null = null;
  markupsHidden = false;
  exporting = false;
  exportError: string | null = null;

  compareLeftId = '';
  compareRightId = '';

  newX: number | null = null;
  newY: number | null = null;
  newNote = '';
  adding = false;
  markupError: string | null = null;

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly http: HttpClient,
    private readonly revisionsService: RevisionsService,
    private readonly markupsService: MarkupsService,
    private readonly drawingService: DrawingService
  ) {}

  ngOnInit(): void {
    this.drawingId = this.route.snapshot.paramMap.get('drawingId');
    this.projectId = this.route.snapshot.paramMap.get('projectId');
    if (!this.drawingId) {
      this.state = 'error';
      return;
    }

    // Load the project's sheet list (in parallel with revisions). If the route
    // has no projectId, we leave sheets empty and the prev/next buttons stay
    // disabled — better than breaking the viewer for deep-linked URLs.
    if (this.projectId) {
      this.http.get<Sheet[]>(`/api/projects/${this.projectId}/drawings`).subscribe({
        next: list => {
          this.sheets = list;
          this.currentSheetIndex = list.findIndex(s => s.id === this.drawingId);
        },
        error: () => { this.sheets = []; this.currentSheetIndex = -1; }
      });
    }

    this.revisionsService.list(this.drawingId).subscribe({
      next: list => {
        this.revisions = list;
        const first = list[0];
        if (!first) {
          this.state = 'error';
          return;
        }
        // Prefill compare picker with the two most recent revisions so the
        // field user has a ready pair without hunting through the list.
        if (list.length >= 2) {
          this.compareLeftId = list[1].id;
          this.compareRightId = list[0].id;
        }
        this.selectRevision(first.id);
      },
      error: () => (this.state = 'error')
    });
  }

  selectRevision(id: string): void {
    const found = this.revisions.find(r => r.id === id) ?? null;
    if (!found) return;
    this.selected = found;
    this.markupError = null;
    this.measureResult = null;
    this.measurePointA = null;
    this.pendingPin = null;
    this.svgContent = null;

    this.markupsService.list(found.id).subscribe({
      next: list => {
        this.markups = list;
        this.state = 'ok';
      },
      error: () => (this.state = 'error')
    });

    if (this.drawingId) {
      this.drawingService.listLayers(this.drawingId, found.id).subscribe({
        next: layers => (this.layers = layers),
        error: () => (this.layers = [])
      });

      this.drawingService.getViewerState(this.drawingId).subscribe({
        next: (vs: ViewerState) => {
          this.viewportState = {
            zoomPercent: vs.zoomPercent,
            panX: vs.panX,
            panY: vs.panY,
            rotationDegrees: vs.rotationDegrees as 0 | 90 | 180 | 270
          };
          this.hiddenLayers = vs.hiddenLayers ?? [];
          this.snapEnabled = vs.snapEnabled;
        },
        error: () => {}
      });

      this.drawingService.fetchSvgContent(this.drawingId, found.id).subscribe({
        next: content => (this.svgContent = content),
        error: () => (this.svgContent = null)
      });
    }
  }

  goToSheet(drawingId: string): void {
    if (!this.projectId || !drawingId || drawingId === this.drawingId) return;
    this.router.navigate(['/projects', this.projectId, 'drawings', drawingId]);
  }

  currentRevisionIndex(): number {
    if (!this.selected) return 0;
    const idx = this.revisions.findIndex(r => r.id === this.selected?.id);
    return idx < 0 ? 0 : idx;
  }

  selectRevisionByIndex(idx: number): void {
    if (Number.isNaN(idx) || idx < 0 || idx >= this.revisions.length) return;
    const target = this.revisions[idx];
    if (target && target.id !== this.selected?.id) {
      this.selectRevision(target.id);
    }
  }

  prevSheet(): void {
    if (this.currentSheetIndex > 0) {
      this.goToSheet(this.sheets[this.currentSheetIndex - 1].id);
    }
  }

  nextSheet(): void {
    if (this.currentSheetIndex >= 0 && this.currentSheetIndex < this.sheets.length - 1) {
      this.goToSheet(this.sheets[this.currentSheetIndex + 1].id);
    }
  }

  openCompare(): void {
    if (!this.projectId || !this.drawingId) return;
    if (!this.compareLeftId || !this.compareRightId) return;
    this.router.navigate(
      ['/projects', this.projectId, 'drawings', this.drawingId, 'compare'],
      { queryParams: { left: this.compareLeftId, right: this.compareRightId } }
    );
  }

  toggleMarkupGroup(): void {
    this.markupsHidden = !this.markupsHidden;
  }

  exportPng(): void {
    if (!this.selected) return;
    this.exporting = true;
    this.exportError = null;
    this.markupsService.exportPng(this.selected.id, this.csrf()).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `markup-export-${this.selected?.id ?? 'revision'}.png`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        URL.revokeObjectURL(url);
        this.exporting = false;
      },
      error: (err: HttpErrorResponse) => {
        this.exporting = false;
        this.exportError = err.error?.message ?? 'Unable to export PNG.';
      }
    });
  }

  setPickMode(mode: PickMode): void {
    this.pickMode = mode;
    this.markupError = null;
    this.pendingPin = null;
    this.measurePointA = null;
    this.measureResult = null;
  }

  onViewportChange(next: ViewportState): void {
    this.viewportState = next;
    if (this.drawingId) {
      this.drawingService.putViewerState(this.drawingId, {
        zoomPercent: next.zoomPercent,
        panX: next.panX,
        panY: next.panY,
        rotationDegrees: next.rotationDegrees
      }).subscribe({ error: () => {} });
    }
  }

  onHiddenLayersChange(layers: string[]): void {
    this.hiddenLayers = layers;
    if (this.drawingId) {
      this.drawingService.putViewerState(this.drawingId, { hiddenLayers: layers })
        .subscribe({ error: () => {} });
    }
  }

  onSnapChange(enabled: boolean): void {
    this.snapEnabled = enabled;
    if (this.drawingId) {
      this.drawingService.putViewerState(this.drawingId, { snapEnabled: enabled })
        .subscribe({ error: () => {} });
    }
  }

  onCanvasPoint(point: Point): void {
    if (this.pickMode === 'pin') {
      this.pendingPin = point;
      this.newNote = '';
      return;
    }
    if (this.pickMode === 'measure') {
      if (!this.measurePointA) {
        this.measurePointA = point;
        this.measureResult = null;
        return;
      }
      if (this.drawingId && this.selected) {
        this.drawingService.measure(
          this.drawingId, this.selected.id,
          this.measurePointA, point
        ).subscribe({
          next: r => (this.measureResult = r),
          error: (e: HttpErrorResponse) => (this.markupError = e.error?.message ?? 'Measure failed.')
        });
      }
      this.measurePointA = null;
    }
  }

  onCanvasRect(rect: { x: number; y: number; w: number; h: number }): void {
    if (!this.selected) return;
    const body: CreateMarkupInput = {
      type: 'HIGHLIGHT_RECT',
      color: this.sketchColor,
      geometry: { x: rect.x, y: rect.y, width: rect.w, height: rect.h }
    };
    this.createMarkup(body);
  }

  onCanvasPath(points: Point[]): void {
    if (!this.selected || points.length === 0) return;
    const body: CreateMarkupInput = {
      type: 'SKETCH',
      color: this.sketchColor,
      geometry: { strokeWidth: this.sketchStroke, points }
    };
    this.createMarkup(body);
  }

  confirmPin(): void {
    if (!this.pendingPin || !this.selected) return;
    const body: CreateMarkupInput = {
      type: 'PIN',
      color: 'RED',
      geometry: { x: this.pendingPin.x, y: this.pendingPin.y },
      noteText: this.newNote || undefined
    };
    this.createMarkup(body, () => {
      this.pendingPin = null;
      this.newNote = '';
    });
  }

  cancelPendingPin(): void {
    this.pendingPin = null;
    this.newNote = '';
  }

  addPinManual(event: Event): void {
    event.preventDefault();
    if (!this.selected || this.newX == null || this.newY == null) return;
    const body: CreateMarkupInput = {
      type: 'PIN',
      color: 'RED',
      geometry: { x: this.newX, y: this.newY },
      noteText: this.newNote || undefined
    };
    this.adding = true;
    this.createMarkup(body, () => {
      this.adding = false;
      this.newX = null;
      this.newY = null;
      this.newNote = '';
    }, () => (this.adding = false));
  }

  addPin(event: Event): void {
    // Back-compat alias kept so existing specs that call component.addPin() still pass.
    this.addPinManual(event);
  }

  private createMarkup(body: CreateMarkupInput, onDone?: () => void, onError?: () => void): void {
    if (!this.selected) return;
    this.markupError = null;
    this.markupsService.create(this.selected.id, body, this.csrf()).subscribe({
      next: created => {
        this.markups = [...this.markups, created];
        onDone?.();
      },
      error: (e: HttpErrorResponse) => {
        this.markupError = e.error?.message ?? 'Unable to save markup.';
        onError?.();
      }
    });
  }

  removeMarkup(markup: Markup): void {
    if (!this.selected) return;
    this.markupsService.remove(this.selected.id, markup.id, this.csrf()).subscribe({
      next: () => (this.markups = this.markups.filter(m => m.id !== markup.id)),
      error: (e: HttpErrorResponse) => {
        this.markupError = e.error?.message ?? 'Unable to delete markup.';
      }
    });
  }

  private csrf(): string {
    const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }
}
