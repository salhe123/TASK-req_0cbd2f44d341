import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface SearchHit {
  type: 'Drawing' | 'Markup' | string;
  id: string;
  projectId: string;
  title: string;
  snippet: string;
  rank: number;
}

export interface SearchResponse {
  scope: string;
  hits: SearchHit[];
}

@Injectable({ providedIn: 'root' })
export class SearchService {
  constructor(private readonly http: HttpClient) {}

  search(q: string, projectId?: string, scope?: string): Observable<SearchResponse> {
    let params = new HttpParams().set('q', q);
    if (projectId) params = params.set('projectId', projectId);
    if (scope) params = params.set('scope', scope);
    return this.http.get<SearchResponse>('/api/search', { params });
  }
}
