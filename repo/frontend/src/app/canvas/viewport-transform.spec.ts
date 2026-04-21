import {
  VALID_ROTATIONS, ZOOM_MAX, ZOOM_MIN, clampZoom, defaultState,
  fitToScreen, isValidRotation, pan, rotate, zoomAroundCursor
} from './viewport-transform';

describe('viewport-transform', () => {
  it('clampZoom keeps values inside [10, 2000]', () => {
    expect(clampZoom(0)).toBe(ZOOM_MIN);
    expect(clampZoom(-50)).toBe(ZOOM_MIN);
    expect(clampZoom(100)).toBe(100);
    expect(clampZoom(5000)).toBe(ZOOM_MAX);
  });

  it('clampZoom rejects NaN safely', () => {
    expect(clampZoom(Number.NaN)).toBe(ZOOM_MIN);
  });

  it('wheel zoom keeps the point under the cursor stationary in drawing space', () => {
    const state = { zoomPercent: 100, panX: 0, panY: 0, rotationDegrees: 0 as const };
    const cursor = { x: 200, y: 100 };
    const zoomed = zoomAroundCursor(state, 100, cursor.x, cursor.y);
    expect(zoomed.zoomPercent).toBe(200);
    // Drawing-space point under cursor before = cursor / 1 = (200, 100)
    // After zoom, that drawing point should still be at screen (200, 100)
    const afterScale = zoomed.zoomPercent / 100;
    const drawX = (cursor.x - zoomed.panX) / afterScale;
    const drawY = (cursor.y - zoomed.panY) / afterScale;
    expect(drawX).toBeCloseTo(200, 4);
    expect(drawY).toBeCloseTo(100, 4);
  });

  it('wheel zoom does not exceed upper bound', () => {
    const state = { zoomPercent: ZOOM_MAX, panX: 0, panY: 0, rotationDegrees: 0 as const };
    const zoomed = zoomAroundCursor(state, 500, 100, 100);
    expect(zoomed.zoomPercent).toBe(ZOOM_MAX);
  });

  it('wheel zoom does not go below lower bound', () => {
    const state = { zoomPercent: ZOOM_MIN, panX: 0, panY: 0, rotationDegrees: 0 as const };
    const zoomed = zoomAroundCursor(state, -500, 100, 100);
    expect(zoomed.zoomPercent).toBe(ZOOM_MIN);
  });

  it('pan accumulates deltas', () => {
    const state = { zoomPercent: 100, panX: 10, panY: 20, rotationDegrees: 0 as const };
    const panned = pan(state, 5, -5);
    expect(panned.panX).toBe(15);
    expect(panned.panY).toBe(15);
  });

  it('fitToScreen centers the bounding box inside the canvas', () => {
    const box = { minX: 0, minY: 0, maxX: 200, maxY: 100 };
    const canvas = { width: 1000, height: 500 };
    const fitted = fitToScreen(box, canvas);
    // Scale is limited by width (1000/200 = 5) vs height (500/100 = 5), tied → 5
    expect(fitted.zoomPercent).toBe(500);
    // Centered: width 200*5 = 1000, canvas width 1000, pan = 0
    expect(fitted.panX).toBe(0);
    expect(fitted.panY).toBe(0);
  });

  it('fitToScreen centers when aspect ratios differ', () => {
    const box = { minX: 0, minY: 0, maxX: 1000, maxY: 1000 };
    const canvas = { width: 2000, height: 1000 };
    const fitted = fitToScreen(box, canvas);
    // Height-limited: 1000/1000 = 1 → zoom 100
    expect(fitted.zoomPercent).toBe(100);
    // Horizontally centered: (2000 - 1000) / 2 = 500
    expect(fitted.panX).toBe(500);
    expect(fitted.panY).toBe(0);
  });

  it('fitToScreen preserves rotation', () => {
    const box = { minX: 0, minY: 0, maxX: 10, maxY: 10 };
    const canvas = { width: 100, height: 100 };
    const fitted = fitToScreen(box, canvas, 180);
    expect(fitted.rotationDegrees).toBe(180);
  });

  it('isValidRotation only accepts 0/90/180/270', () => {
    for (const r of VALID_ROTATIONS) expect(isValidRotation(r)).toBeTrue();
    expect(isValidRotation(45)).toBeFalse();
    expect(isValidRotation(360)).toBeFalse();
  });

  it('rotate replaces the rotation component', () => {
    const state = defaultState();
    const rotated = rotate(state, 90);
    expect(rotated.rotationDegrees).toBe(90);
    expect(state.rotationDegrees).toBe(0);
  });
});
