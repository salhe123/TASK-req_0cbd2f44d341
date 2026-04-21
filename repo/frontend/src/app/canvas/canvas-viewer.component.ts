import {
  AfterViewInit, Component, ElementRef, EventEmitter, Input,
  OnChanges, OnDestroy, Output, SimpleChanges, ViewChild
} from '@angular/core';
import {
  BoundingBox, CanvasSize, ViewportState, ZOOM_MIN, ZOOM_MAX, clampZoom,
  defaultState, fitToScreen, pan, rotate, zoomAroundCursor, isValidRotation, Rotation
} from './viewport-transform';
import { Layer } from '../services/drawing.service';
import { Markup } from '../services/markups.service';

export interface Point { x: number; y: number; }
export type PickMode = 'none' | 'pin' | 'measure' | 'sketch' | 'highlight';

@Component({
  selector: 'app-canvas-viewer',
  template: `
    <div class="viewer">
      <div class="toolbar">
        <button type="button" (click)="zoomIn()"  [attr.aria-label]="'zoom in'">+</button>
        <button type="button" (click)="zoomOut()" [attr.aria-label]="'zoom out'">-</button>
        <button type="button" (click)="onFit()"   [attr.aria-label]="'fit'">Fit</button>
        <button type="button" (click)="rotate90()" [attr.aria-label]="'rotate'">Rotate</button>
        <label class="snap"><input type="checkbox" [checked]="snapEnabled" (change)="toggleSnap()"/> Snap</label>
        <span class="zoom">{{ state.zoomPercent }}%</span>
        <span class="pick" *ngIf="pickMode !== 'none'" data-testid="canvas-pickmode">
          picking: {{ pickMode }}
        </span>
      </div>
      <canvas #canvas
              class="board"
              [class.picking]="pickMode !== 'none'"
              (wheel)="onWheel($event)"
              (mousedown)="onMouseDown($event)"
              (mousemove)="onMouseMove($event)"
              (mouseup)="onMouseUp($event)"
              (mouseleave)="onMouseLeave()"
              (click)="onClick($event)">
      </canvas>
      <aside class="layers" *ngIf="layers?.length">
        <h3>Layers</h3>
        <ul>
          <li *ngFor="let layer of layers">
            <label>
              <input type="checkbox" [checked]="isVisible(layer)"
                     (change)="toggleLayer(layer, $event)"/>
              <span class="swatch" [style.background]="rgbCss(layer.colorRgb)"></span>
              <span>{{ layer.name }}</span>
            </label>
          </li>
        </ul>
      </aside>
    </div>
  `,
  styles: [`
    .viewer { position: relative; display: grid; grid-template-columns: 1fr 220px; gap: 0.5rem; }
    .toolbar { position: absolute; top: 8px; left: 8px; display: flex; gap: 4px;
               padding: 4px 6px; background: rgba(30,30,30,0.85); border-radius: 4px;
               z-index: 2; color: #eee; font-size: 12px; align-items: center; }
    .toolbar button { padding: 2px 8px; background: #3a3a3a; color: inherit;
                      border: 1px solid #555; border-radius: 2px; }
    .toolbar .snap { display: flex; gap: 4px; align-items: center; }
    .toolbar .zoom { font-variant-numeric: tabular-nums; }
    .toolbar .pick { background: #4a3a1a; padding: 1px 6px; border-radius: 2px; font-size: 10px; }
    .board { width: 100%; height: 480px; background: #222; border: 1px solid #333;
             cursor: grab; display: block; }
    .board.picking { cursor: crosshair; }
    .layers { padding: 0.5rem; background: #252525; border: 1px solid #333; }
    .layers h3 { font-size: 13px; margin: 0 0 0.5rem; }
    .layers ul { list-style: none; padding: 0; margin: 0; }
    .layers li { margin: 2px 0; }
    .layers label { display: flex; gap: 6px; align-items: center; font-size: 12px; }
    .swatch { display: inline-block; width: 12px; height: 12px; border: 1px solid #444; }
  `]
})
export class CanvasViewerComponent implements OnChanges, AfterViewInit, OnDestroy {

  @Input() state: ViewportState = defaultState();
  @Input() layers: Layer[] = [];
  @Input() hiddenLayers: string[] = [];
  @Input() snapEnabled = false;
  @Input() boundingBox: BoundingBox = { minX: 0, minY: 0, maxX: 1000, maxY: 700 };
  @Input() svgContent: string | null = null;
  @Input() pickMode: PickMode = 'none';
  @Input() markups: Markup[] = [];

  @Output() readonly stateChange = new EventEmitter<ViewportState>();
  @Output() readonly hiddenLayersChange = new EventEmitter<string[]>();
  @Output() readonly snapEnabledChange = new EventEmitter<boolean>();
  @Output() readonly pickPoint = new EventEmitter<Point>();
  @Output() readonly pickRect = new EventEmitter<{ x: number; y: number; w: number; h: number }>();
  @Output() readonly pickPath = new EventEmitter<Point[]>();

  @ViewChild('canvas') canvasRef?: ElementRef<HTMLCanvasElement>;

  readonly ZOOM_MIN = ZOOM_MIN;
  readonly ZOOM_MAX = ZOOM_MAX;

  private dragging = false;
  private panning = false;
  private rectStart: Point | null = null;
  private sketchPath: Point[] = [];
  private lastDragX = 0;
  private lastDragY = 0;
  private svgImage: HTMLImageElement | null = null;
  private svgImageUrl: string | null = null;
  private animFrameId: number | null = null;

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['svgContent'] || changes['hiddenLayers']) {
      if (this.svgContent) {
        this.loadSvgImage(this.filteredSvg(this.svgContent));
      } else {
        this.svgImage = null;
        this.scheduleRender();
      }
    } else {
      // Input changes that don't affect the SVG (markups, state, pickMode, …)
      // only need a repaint.
      this.scheduleRender();
    }
  }

  ngAfterViewInit(): void {
    this.scheduleRender();
  }

  ngOnDestroy(): void {
    if (this.animFrameId !== null) cancelAnimationFrame(this.animFrameId);
    this.revokeSvgUrl();
  }

  /**
   * Apply hidden-layer filtering to the SVG by removing `<g data-layer="X">`
   * subtrees (and elements carrying `data-layer` directly). DXF→SVG imports
   * from the backend use this convention so that the viewer can honour
   * per-layer toggles without re-rendering from the DXF source.
   */
  private filteredSvg(content: string): string {
    if (!this.hiddenLayers || this.hiddenLayers.length === 0) return content;
    try {
      const doc = new DOMParser().parseFromString(content, 'image/svg+xml');
      if (doc.getElementsByTagName('parsererror').length > 0) return content;
      const hidden = new Set(this.hiddenLayers);
      const all = Array.from(doc.querySelectorAll('[data-layer]'));
      for (const el of all) {
        const name = el.getAttribute('data-layer') || '';
        if (hidden.has(name)) el.parentNode?.removeChild(el);
      }
      return new XMLSerializer().serializeToString(doc);
    } catch {
      return content;
    }
  }

  private loadSvgImage(svgText: string): void {
    this.revokeSvgUrl();
    const blob = new Blob([svgText], { type: 'image/svg+xml' });
    const url = URL.createObjectURL(blob);
    this.svgImageUrl = url;
    const img = new Image();
    img.onload = () => {
      this.svgImage = img;
      this.scheduleRender();
    };
    img.onerror = () => URL.revokeObjectURL(url);
    img.src = url;
  }

  private revokeSvgUrl(): void {
    if (this.svgImageUrl) {
      URL.revokeObjectURL(this.svgImageUrl);
      this.svgImageUrl = null;
    }
    this.svgImage = null;
  }

  private scheduleRender(): void {
    if (this.animFrameId !== null) cancelAnimationFrame(this.animFrameId);
    this.animFrameId = requestAnimationFrame(() => {
      this.animFrameId = null;
      this.renderFrame();
    });
  }

  private renderFrame(): void {
    const canvas = this.canvasRef?.nativeElement;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    canvas.width = canvas.clientWidth || 1000;
    canvas.height = canvas.clientHeight || 700;

    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = '#222';
    ctx.fillRect(0, 0, canvas.width, canvas.height);

    if (!this.svgImage) {
      ctx.fillStyle = '#555';
      ctx.font = '14px monospace';
      ctx.textAlign = 'center';
      ctx.fillText('No drawing loaded', canvas.width / 2, canvas.height / 2);
      return;
    }

    const scale = this.state.zoomPercent / 100;
    const imgW = this.svgImage.naturalWidth || 800;
    const imgH = this.svgImage.naturalHeight || 600;

    ctx.save();
    ctx.translate(this.state.panX, this.state.panY);
    ctx.rotate((this.state.rotationDegrees * Math.PI) / 180);
    ctx.scale(scale, scale);
    ctx.drawImage(this.svgImage, 0, 0, imgW, imgH);
    ctx.restore();

    // Persisted markup overlay: pins, sketches, and highlight rectangles are
    // rendered on top of the drawing in world coordinates so they pan/zoom
    // with the sheet. Done in a second pass (outside the image transform) so
    // stroke widths stay constant in screen pixels and don't scale with zoom.
    this.renderMarkups(ctx);

    // Live sketch overlay while the user is drawing.
    if (this.pickMode === 'sketch' && this.sketchPath.length > 1) {
      ctx.save();
      ctx.strokeStyle = '#ff3838';
      ctx.lineWidth = 2;
      ctx.beginPath();
      const first = this.worldToScreen(this.sketchPath[0]);
      ctx.moveTo(first.x, first.y);
      for (let i = 1; i < this.sketchPath.length; i++) {
        const p = this.worldToScreen(this.sketchPath[i]);
        ctx.lineTo(p.x, p.y);
      }
      ctx.stroke();
      ctx.restore();
    }

    if (this.pickMode === 'highlight' && this.rectStart && this.panning === false) {
      // handled on mouseup
    }
  }

  private renderMarkups(ctx: CanvasRenderingContext2D): void {
    if (!this.markups || this.markups.length === 0) return;
    const colorOf = (c: string | undefined): string => {
      switch (c) {
        case 'RED': return '#ff3838';
        case 'BLUE': return '#3891ff';
        case 'GREEN': return '#3bcf5d';
        case 'BLACK': return '#111111';
        default: return '#ff3838';
      }
    };
    for (const m of this.markups) {
      const stroke = colorOf(m.color);
      if (m.type === 'PIN' && m.geometry?.x != null && m.geometry?.y != null) {
        const screen = this.worldToScreen({ x: m.geometry.x, y: m.geometry.y });
        ctx.save();
        ctx.fillStyle = stroke;
        ctx.strokeStyle = '#ffffff';
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.arc(screen.x, screen.y, 6, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        if (m.noteText) {
          ctx.fillStyle = '#ffffff';
          ctx.font = '11px sans-serif';
          ctx.textBaseline = 'middle';
          ctx.fillText(m.noteText.length > 40 ? m.noteText.slice(0, 39) + '…' : m.noteText,
            screen.x + 10, screen.y);
        }
        ctx.restore();
      } else if (m.type === 'HIGHLIGHT_RECT' && m.geometry?.x != null && m.geometry?.y != null
                 && m.geometry.width != null && m.geometry.height != null) {
        const a = this.worldToScreen({ x: m.geometry.x, y: m.geometry.y });
        const b = this.worldToScreen({ x: m.geometry.x + m.geometry.width,
                                        y: m.geometry.y + m.geometry.height });
        ctx.save();
        ctx.fillStyle = this.withAlpha(stroke, 0.18);
        ctx.strokeStyle = stroke;
        ctx.lineWidth = 1.5;
        const x = Math.min(a.x, b.x), y = Math.min(a.y, b.y);
        const w = Math.abs(a.x - b.x), h = Math.abs(a.y - b.y);
        ctx.fillRect(x, y, w, h);
        ctx.strokeRect(x, y, w, h);
        ctx.restore();
      } else if (m.type === 'SKETCH' && m.geometry?.points && m.geometry.points.length > 1) {
        ctx.save();
        ctx.strokeStyle = stroke;
        ctx.lineWidth = m.geometry.strokeWidth ?? 2;
        ctx.lineJoin = 'round';
        ctx.lineCap = 'round';
        ctx.beginPath();
        const first = this.worldToScreen(m.geometry.points[0]);
        ctx.moveTo(first.x, first.y);
        for (let i = 1; i < m.geometry.points.length; i++) {
          const p = this.worldToScreen(m.geometry.points[i]);
          ctx.lineTo(p.x, p.y);
        }
        ctx.stroke();
        ctx.restore();
      }
    }
  }

  private withAlpha(hex: string, alpha: number): string {
    const h = hex.startsWith('#') ? hex.slice(1) : hex;
    const r = parseInt(h.substring(0, 2), 16);
    const g = parseInt(h.substring(2, 4), 16);
    const b = parseInt(h.substring(4, 6), 16);
    return `rgba(${r},${g},${b},${alpha})`;
  }

  isVisible(layer: Layer): boolean {
    return !(this.hiddenLayers || []).includes(layer.name);
  }

  rgbCss(rgb: number): string {
    const r = (rgb >> 16) & 0xff;
    const g = (rgb >> 8) & 0xff;
    const b = rgb & 0xff;
    return `rgb(${r},${g},${b})`;
  }

  toggleLayer(layer: Layer, evt: Event): void {
    const checked = (evt.target as HTMLInputElement).checked;
    const current = new Set(this.hiddenLayers || []);
    if (checked) current.delete(layer.name);
    else current.add(layer.name);
    this.hiddenLayersChange.emit(Array.from(current));
  }

  toggleSnap(): void {
    this.snapEnabledChange.emit(!this.snapEnabled);
  }

  zoomIn(): void { this.emitZoom(10); }
  zoomOut(): void { this.emitZoom(-10); }

  onFit(): void {
    const size = this.canvasSize();
    const next = fitToScreen(this.boundingBox, size, this.currentRotation());
    this.stateChange.emit(next);
    this.scheduleRender();
  }

  rotate90(): void {
    const next = ((this.state.rotationDegrees + 90) % 360) as Rotation;
    if (!isValidRotation(next)) return;
    this.stateChange.emit(rotate(this.state, next));
    this.scheduleRender();
  }

  onWheel(evt: WheelEvent): void {
    evt.preventDefault();
    const step = evt.deltaY < 0 ? 10 : -10;
    const { x, y } = this.cursorInCanvas(evt);
    const next = zoomAroundCursor(this.state, step, x, y);
    this.stateChange.emit(next);
    this.scheduleRender();
  }

  onMouseDown(evt: MouseEvent): void {
    const cursor = this.cursorInCanvas(evt);
    if (this.pickMode === 'highlight') {
      this.rectStart = this.screenToWorld(cursor);
      return;
    }
    if (this.pickMode === 'sketch') {
      this.sketchPath = [this.screenToWorld(cursor)];
      this.dragging = true;
      return;
    }
    // Default: pan drag. Only fires when not in a placement mode.
    this.panning = true;
    this.lastDragX = evt.clientX;
    this.lastDragY = evt.clientY;
  }

  onMouseMove(evt: MouseEvent): void {
    if (this.panning) {
      const dx = evt.clientX - this.lastDragX;
      const dy = evt.clientY - this.lastDragY;
      this.lastDragX = evt.clientX;
      this.lastDragY = evt.clientY;
      this.stateChange.emit(pan(this.state, dx, dy));
      this.scheduleRender();
      return;
    }
    if (this.dragging && this.pickMode === 'sketch') {
      const p = this.screenToWorld(this.cursorInCanvas(evt));
      // Drop near-duplicate points to keep path size manageable.
      const last = this.sketchPath[this.sketchPath.length - 1];
      if (!last || Math.hypot(p.x - last.x, p.y - last.y) > 1) {
        this.sketchPath.push(p);
        this.scheduleRender();
      }
    }
  }

  onMouseUp(evt?: MouseEvent): void {
    if (this.panning) {
      this.panning = false;
      return;
    }
    if (this.pickMode === 'highlight' && this.rectStart && evt) {
      const end = this.screenToWorld(this.cursorInCanvas(evt));
      const a = this.snap(this.rectStart);
      const b = this.snap(end);
      this.rectStart = null;
      const rect = {
        x: Math.min(a.x, b.x), y: Math.min(a.y, b.y),
        w: Math.abs(a.x - b.x), h: Math.abs(a.y - b.y)
      };
      if (rect.w > 0 && rect.h > 0) this.pickRect.emit(rect);
      return;
    }
    if (this.dragging && this.pickMode === 'sketch' && this.sketchPath.length > 1) {
      this.pickPath.emit(this.sketchPath.map(p => this.snap(p)));
      this.sketchPath = [];
      this.dragging = false;
      this.scheduleRender();
    }
  }

  onMouseLeave(): void {
    this.panning = false;
    this.dragging = false;
    this.rectStart = null;
    this.sketchPath = [];
  }

  onClick(evt: MouseEvent): void {
    if (this.pickMode !== 'pin' && this.pickMode !== 'measure') return;
    const world = this.screenToWorld(this.cursorInCanvas(evt));
    this.pickPoint.emit(this.snap(world));
  }

  private emitZoom(delta: number): void {
    const next = clampZoom(this.state.zoomPercent + delta);
    this.stateChange.emit({ ...this.state, zoomPercent: next });
    this.scheduleRender();
  }

  private currentRotation(): Rotation {
    return isValidRotation(this.state.rotationDegrees) ? this.state.rotationDegrees : 0;
  }

  private cursorInCanvas(evt: MouseEvent): Point {
    const canvas = this.canvasRef?.nativeElement;
    if (!canvas) return { x: evt.clientX, y: evt.clientY };
    const rect = canvas.getBoundingClientRect();
    return { x: evt.clientX - rect.left, y: evt.clientY - rect.top };
  }

  private canvasSize(): CanvasSize {
    const canvas = this.canvasRef?.nativeElement;
    if (!canvas) return { width: 1000, height: 700 };
    const rect = canvas.getBoundingClientRect();
    return { width: rect.width || 1000, height: rect.height || 700 };
  }

  /**
   * Invert the canvas transform: canvas-pixel coordinates → drawing coords.
   * Mirrors the forward transform applied in renderFrame(): translate →
   * rotate → scale. We only support 90° multiples for rotation.
   */
  screenToWorld(p: Point): Point {
    const scale = Math.max(0.0001, this.state.zoomPercent / 100);
    const dx = p.x - this.state.panX;
    const dy = p.y - this.state.panY;
    const rot = ((this.state.rotationDegrees % 360) + 360) % 360;
    let rx = dx, ry = dy;
    if (rot === 90)  { rx =  dy; ry = -dx; }
    if (rot === 180) { rx = -dx; ry = -dy; }
    if (rot === 270) { rx = -dy; ry =  dx; }
    return { x: rx / scale, y: ry / scale };
  }

  worldToScreen(p: Point): Point {
    const scale = this.state.zoomPercent / 100;
    const rot = ((this.state.rotationDegrees % 360) + 360) % 360;
    let rx = p.x * scale, ry = p.y * scale;
    if (rot === 90)  { const tx = -ry; ry =  rx; rx = tx; }
    if (rot === 180) { rx = -rx; ry = -ry; }
    if (rot === 270) { const tx =  ry; ry = -rx; rx = tx; }
    return { x: rx + this.state.panX, y: ry + this.state.panY };
  }

  private snap(p: Point): Point {
    return this.snapEnabled
      ? { x: Math.round(p.x), y: Math.round(p.y) }
      : p;
  }
}
