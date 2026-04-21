import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CanvasViewerComponent } from './canvas-viewer.component';
import { CommonModule } from '@angular/common';
import { defaultState, ZOOM_MIN, ZOOM_MAX } from './viewport-transform';

describe('CanvasViewerComponent', () => {
  let fixture: ComponentFixture<CanvasViewerComponent>;
  let component: CanvasViewerComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CommonModule],
      declarations: [CanvasViewerComponent]
    }).compileComponents();
    fixture = TestBed.createComponent(CanvasViewerComponent);
    component = fixture.componentInstance;
    component.state = defaultState();
    component.boundingBox = { minX: 0, minY: 0, maxX: 1000, maxY: 700 };
    component.layers = [];
    component.hiddenLayers = [];
    fixture.detectChanges();
  });

  it('creates', () => {
    expect(component).toBeTruthy();
  });

  it('wheel zoom stays inside the [10,2000] bound', () => {
    const seen: number[] = [];
    component.stateChange.subscribe(s => seen.push(s.zoomPercent));

    // Zoom in many times: should cap at ZOOM_MAX.
    for (let i = 0; i < 500; i++) {
      component.onWheel(new WheelEvent('wheel', { deltaY: -50, clientX: 0, clientY: 0 }));
    }
    component.state = { ...component.state, zoomPercent: seen[seen.length - 1] };
    expect(component.state.zoomPercent).toBeLessThanOrEqual(ZOOM_MAX);

    // Zoom out many times: should bottom at ZOOM_MIN.
    for (let i = 0; i < 500; i++) {
      component.onWheel(new WheelEvent('wheel', { deltaY: 50, clientX: 0, clientY: 0 }));
      component.state = { ...component.state, zoomPercent: seen[seen.length - 1] };
    }
    expect(component.state.zoomPercent).toBeGreaterThanOrEqual(ZOOM_MIN);
  });

  it('zoomIn/zoomOut step by ±10 and clamp', () => {
    let last: any = null;
    component.stateChange.subscribe(s => (last = s));

    component.state = { ...defaultState(), zoomPercent: 100 };
    component.zoomIn();
    expect(last.zoomPercent).toBe(110);

    component.state = { ...defaultState(), zoomPercent: ZOOM_MAX };
    component.zoomIn();
    expect(last.zoomPercent).toBe(ZOOM_MAX);

    component.state = { ...defaultState(), zoomPercent: ZOOM_MIN };
    component.zoomOut();
    expect(last.zoomPercent).toBe(ZOOM_MIN);
  });

  it('fit emits a centered transform', () => {
    // Force a predictable canvas size by stubbing the element.
    const fake = document.createElement('canvas');
    Object.defineProperty(fake, 'getBoundingClientRect', {
      value: () => ({ width: 1000, height: 500, left: 0, top: 0, right: 1000, bottom: 500 } as DOMRect)
    });
    (component as any).canvasRef = { nativeElement: fake };
    component.boundingBox = { minX: 0, minY: 0, maxX: 200, maxY: 100 };

    let last: any = null;
    component.stateChange.subscribe(s => (last = s));
    component.onFit();

    expect(last.zoomPercent).toBe(500);
    expect(last.panX).toBe(0);
    expect(last.panY).toBe(0);
  });

  it('rotate90 cycles through 0 → 90 → 180 → 270 → 0', () => {
    let last: any = null;
    component.stateChange.subscribe(s => (last = s));

    component.state = { ...defaultState(), rotationDegrees: 0 };
    component.rotate90();
    expect(last.rotationDegrees).toBe(90);

    component.state = { ...defaultState(), rotationDegrees: 270 };
    component.rotate90();
    expect(last.rotationDegrees).toBe(0);
  });

  it('layer toggle emits the new hiddenLayers payload', () => {
    const layer = { id: 'L1', name: 'WALLS', colorRgb: 0xff0000, defaultVisible: true };
    component.layers = [layer];
    component.hiddenLayers = [];

    // `any` keeps TS strict-mode narrowing from locking `emitted` to the
    // initial `null` after the synchronous subscribe callback fires.
    let emitted: any = null;
    component.hiddenLayersChange.subscribe(x => (emitted = x));

    // Un-check the visibility box → layer should be hidden.
    const evt = { target: { checked: false } } as unknown as Event;
    component.toggleLayer(layer, evt);
    expect(emitted).toEqual(['WALLS']);

    component.hiddenLayers = ['WALLS'];
    const evt2 = { target: { checked: true } } as unknown as Event;
    component.toggleLayer(layer, evt2);
    expect(emitted).toEqual([]);
  });

  it('drag-pan accumulates deltas', () => {
    let last: any = null;
    component.stateChange.subscribe(s => (last = s));
    component.onMouseDown({ clientX: 100, clientY: 100 } as MouseEvent);
    component.onMouseMove({ clientX: 110, clientY: 105 } as MouseEvent);
    expect(last.panX).toBe(10);
    expect(last.panY).toBe(5);
    component.onMouseUp();
    component.onMouseMove({ clientX: 200, clientY: 200 } as MouseEvent);
    // No further emission after mouseup; `last` keeps the old value.
    expect(last.panX).toBe(10);
  });

  it('snap toggle emits the inverse boolean', () => {
    let seen: boolean | null = null;
    component.snapEnabledChange.subscribe(v => (seen = v));
    component.snapEnabled = false;
    component.toggleSnap();
    expect(seen).toBeTrue();
    component.snapEnabled = true;
    component.toggleSnap();
    expect(seen).toBeFalse();
  });

  it('isVisible reports hidden status', () => {
    component.hiddenLayers = ['WALLS'];
    expect(component.isVisible({ id: '1', name: 'WALLS', colorRgb: 0, defaultVisible: true })).toBeFalse();
    expect(component.isVisible({ id: '2', name: 'DOORS', colorRgb: 0, defaultVisible: true })).toBeTrue();
  });

  it('rgbCss converts 0xRRGGBB to css rgb()', () => {
    expect(component.rgbCss(0xff0000)).toBe('rgb(255,0,0)');
    expect(component.rgbCss(0x00ff00)).toBe('rgb(0,255,0)');
  });
});
