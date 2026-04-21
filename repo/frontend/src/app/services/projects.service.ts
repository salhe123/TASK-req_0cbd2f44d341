import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Project {
  id: string;
  name: string;
  description?: string;
  defaultUnit: string;
  retentionDays: number;
  retentionEnabled: boolean;
  createdAt: string;
  createdBy?: string;
}

@Injectable({ providedIn: 'root' })
export class ProjectsService {
  constructor(private readonly http: HttpClient) {}

  list(): Observable<Project[]> {
    return this.http.get<Project[]>('/api/projects');
  }

  get(id: string): Observable<Project> {
    return this.http.get<Project>(`/api/projects/${id}`);
  }

  create(body: Partial<Project> & { name: string }, csrfToken: string): Observable<Project> {
    return this.http.post<Project>('/api/projects', body, {
      headers: { 'X-XSRF-TOKEN': csrfToken }
    });
  }

  update(id: string, body: Partial<Project>, csrfToken: string): Observable<Project> {
    return this.http.put<Project>(`/api/projects/${id}`, body, {
      headers: { 'X-XSRF-TOKEN': csrfToken }
    });
  }

  remove(id: string, csrfToken: string): Observable<void> {
    return this.http.delete<void>(`/api/projects/${id}`, {
      headers: { 'X-XSRF-TOKEN': csrfToken }
    });
  }
}
