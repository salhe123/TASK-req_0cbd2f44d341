import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface ViewerState {
  drawingId: string;
  zoomPercent: number;
  panX: number;
  panY: number;
  rotationDegrees: number;
  hiddenLayers: string[];
  snapEnabled: boolean;
  updatedAt: string;
}

export interface Layer {
  id: string;
  name: string;
  colorRgb: number;
  defaultVisible: boolean;
}

export interface MeasureResponse {
  distanceText: string;
  unit: string;
  rawDistance: string;
}

@Injectable({ providedIn: 'root' })
export class DrawingService {
  constructor(private readonly http: HttpClient) {}

  getViewerState(drawingId: string): Observable<ViewerState> {
    return this.http.get<ViewerState>(`/api/drawings/${drawingId}/viewer-state`);
  }

  putViewerState(drawingId: string, patch: Partial<ViewerState>): Observable<ViewerState> {
    return this.http.put<ViewerState>(`/api/drawings/${drawingId}/viewer-state`, patch);
  }

  listLayers(drawingId: string, revisionId: string): Observable<Layer[]> {
    return this.http.get<Layer[]>(`/api/drawings/${drawingId}/revisions/${revisionId}/layers`);
  }

  measure(drawingId: string, revisionId: string,
          pointA: { x: number; y: number }, pointB: { x: number; y: number }): Observable<MeasureResponse> {
    return this.http.post<MeasureResponse>(
      `/api/drawings/${drawingId}/revisions/${revisionId}/measure`,
      { pointA, pointB }
    );
  }

  fileUrl(drawingId: string, revisionId: string): string {
    return `/api/drawings/${drawingId}/revisions/${revisionId}/file`;
  }

  thumbnailUrl(drawingId: string, revisionId: string): string {
    return `/api/drawings/${drawingId}/revisions/${revisionId}/thumbnail`;
  }

  fetchSvgContent(drawingId: string, revisionId: string): Observable<string> {
    return this.http.get(
      `/api/drawings/${drawingId}/revisions/${revisionId}/file`,
      { responseType: 'text' }
    );
  }
}
