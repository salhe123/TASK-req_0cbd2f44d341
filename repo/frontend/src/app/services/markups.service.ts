import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface MarkupGeometry {
  x?: number;
  y?: number;
  width?: number;
  height?: number;
  strokeWidth?: number;
  points?: Array<{ x: number; y: number }>;
}

export interface Markup {
  id: string;
  drawingRevisionId: string;
  authorUserId?: string;
  type: 'PIN' | 'SKETCH' | 'HIGHLIGHT_RECT';
  geometry: MarkupGeometry;
  noteText?: string;
  color: 'RED' | 'BLUE' | 'GREEN' | 'BLACK';
  copiedFromMarkupId?: string;
  createdAt: string;
  updatedAt: string;
  deletedAt?: string;
}

export interface CreateMarkupInput {
  type: Markup['type'];
  geometry: MarkupGeometry;
  noteText?: string;
  color: Markup['color'];
}

@Injectable({ providedIn: 'root' })
export class MarkupsService {
  constructor(private readonly http: HttpClient) {}

  list(revisionId: string): Observable<Markup[]> {
    return this.http.get<Markup[]>(`/api/revisions/${revisionId}/markups`);
  }

  create(revisionId: string, body: CreateMarkupInput, csrfToken: string): Observable<Markup> {
    return this.http.post<Markup>(
      `/api/revisions/${revisionId}/markups`,
      body,
      { headers: { 'X-XSRF-TOKEN': csrfToken } }
    );
  }

  remove(revisionId: string, markupId: string, csrfToken: string): Observable<void> {
    return this.http.delete<void>(
      `/api/revisions/${revisionId}/markups/${markupId}`,
      { headers: { 'X-XSRF-TOKEN': csrfToken } }
    );
  }

  exportPng(revisionId: string, csrfToken: string, body?: unknown): Observable<Blob> {
    return this.http.post(
      `/api/revisions/${revisionId}/markups:export-png`,
      body ?? {},
      { headers: { 'X-XSRF-TOKEN': csrfToken }, responseType: 'blob' }
    );
  }
}
