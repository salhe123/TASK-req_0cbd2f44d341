/**
 * Pure viewport-transform math. No DOM, no Angular. Exercised directly by
 * Karma specs and reused inside the canvas component — keeping the maths
 * separate makes the hard cases (wheel clamping, fit-to-screen) provable.
 */

export const ZOOM_MIN = 10;
export const ZOOM_MAX = 2000;
export const VALID_ROTATIONS = [0, 90, 180, 270] as const;
export type Rotation = typeof VALID_ROTATIONS[number];

export interface ViewportState {
  zoomPercent: number;
  panX: number;
  panY: number;
  rotationDegrees: Rotation;
}

export interface BoundingBox {
  minX: number;
  minY: number;
  maxX: number;
  maxY: number;
}

export interface CanvasSize {
  width: number;
  height: number;
}

export function defaultState(): ViewportState {
  return { zoomPercent: 100, panX: 0, panY: 0, rotationDegrees: 0 };
}

export function clampZoom(zoomPercent: number): number {
  if (Number.isNaN(zoomPercent)) return ZOOM_MIN;
  return Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, Math.round(zoomPercent)));
}

export function isValidRotation(value: number): value is Rotation {
  return (VALID_ROTATIONS as readonly number[]).includes(value);
}

/**
 * Zoom around a screen-space cursor point so the drawing point under the
 * cursor stays under the cursor. Returns a new state; the previous state
 * is not mutated.
 */
export function zoomAroundCursor(state: ViewportState, delta: number,
                                 cursorX: number, cursorY: number): ViewportState {
  const nextZoom = clampZoom(state.zoomPercent + delta);
  if (nextZoom === state.zoomPercent) return { ...state };
  const scaleBefore = state.zoomPercent / 100;
  const scaleAfter  = nextZoom / 100;
  // Drawing-space point under the cursor
  const drawX = (cursorX - state.panX) / scaleBefore;
  const drawY = (cursorY - state.panY) / scaleBefore;
  return {
    zoomPercent: nextZoom,
    panX: cursorX - drawX * scaleAfter,
    panY: cursorY - drawY * scaleAfter,
    rotationDegrees: state.rotationDegrees
  };
}

export function pan(state: ViewportState, dx: number, dy: number): ViewportState {
  return {
    ...state,
    panX: state.panX + dx,
    panY: state.panY + dy
  };
}

/**
 * Fit the given bounding box into the canvas, centered. Assumes an
 * un-rotated layout and returns state with rotation preserved.
 */
export function fitToScreen(box: BoundingBox, canvas: CanvasSize,
                            previousRotation: Rotation = 0): ViewportState {
  const boxWidth  = Math.max(1, box.maxX - box.minX);
  const boxHeight = Math.max(1, box.maxY - box.minY);
  const scale = Math.min(canvas.width / boxWidth, canvas.height / boxHeight);
  const zoom = clampZoom(scale * 100);
  const effectiveScale = zoom / 100;
  // Center the scaled box in the canvas.
  const panX = (canvas.width  - boxWidth  * effectiveScale) / 2 - box.minX * effectiveScale;
  const panY = (canvas.height - boxHeight * effectiveScale) / 2 - box.minY * effectiveScale;
  return { zoomPercent: zoom, panX, panY, rotationDegrees: previousRotation };
}

export function rotate(state: ViewportState, nextRotation: Rotation): ViewportState {
  return { ...state, rotationDegrees: nextRotation };
}
