import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Revision {
  id: string;
  drawingId: string;
  revisionNumber: number;
  fileSha256: string;
  uploadedAt: string;
  uploadedAtFormatted?: string;
  uploadedBy?: string;
  status: 'ACTIVE' | 'SOFT_DELETED' | 'PINNED';
  fileUrl: string;
  thumbnailUrl: string;
  softDeletedAt?: string;
}

export interface CompareResult {
  drawingId: string;
  left: Revision;
  right: Revision;
}

@Injectable({ providedIn: 'root' })
export class RevisionsService {
  constructor(private readonly http: HttpClient) {}

  list(drawingId: string): Observable<Revision[]> {
    return this.http.get<Revision[]>(`/api/drawings/${drawingId}/revisions`);
  }

  compare(drawingId: string, left: string, right: string): Observable<CompareResult> {
    return this.http.get<CompareResult>(
      `/api/drawings/${drawingId}/revisions/compare`,
      { params: { left, right } }
    );
  }
}
