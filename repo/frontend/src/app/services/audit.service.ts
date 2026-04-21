import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface AuditLogEntry {
  id: string;
  actorUserId?: string;
  action: string;
  resourceType?: string;
  resourceId?: string;
  sourceIp?: string;
  beforeJson?: string;
  afterJson?: string;
  createdAt: string;
}

export interface AuditPage {
  page: number;
  size: number;
  results: AuditLogEntry[];
}

export interface AuditQuery {
  actorUserId?: string;
  projectId?: string;
  action?: string;
  dateFrom?: string;
  dateTo?: string;
  page?: number;
  size?: number;
}

@Injectable({ providedIn: 'root' })
export class AuditService {
  constructor(private readonly http: HttpClient) {}

  list(q: AuditQuery = {}): Observable<AuditPage> {
    let params = new HttpParams();
    Object.entries(q).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') {
        params = params.set(k, String(v));
      }
    });
    return this.http.get<AuditPage>('/api/admin/audit/logs', { params });
  }
}
