import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface AdminUser {
  id: string;
  username: string;
  role: 'ADMIN' | 'VIEWER';
  active: boolean;
  locked: boolean;
  lockedUntil?: string;
  lastActivityAt?: string;
  createdAt: string;
}

export interface Assignment {
  projectId: string;
  userId: string;
  username: string;
  role: string;
}

@Injectable({ providedIn: 'root' })
export class UsersAdminService {
  constructor(private readonly http: HttpClient) {}

  list(): Observable<AdminUser[]> {
    return this.http.get<AdminUser[]>('/api/admin/users');
  }

  create(body: { username: string; password: string; role: string }, csrf: string): Observable<AdminUser> {
    return this.http.post<AdminUser>('/api/admin/users', body,
      { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  update(id: string, body: { username?: string; role?: string; active?: boolean }, csrf: string): Observable<AdminUser> {
    return this.http.put<AdminUser>(`/api/admin/users/${id}`, body,
      { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  unlock(id: string, csrf: string): Observable<AdminUser> {
    return this.http.put<AdminUser>(`/api/admin/users/${id}/unlock`, {},
      { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  resetPassword(id: string, newPassword: string, csrf: string): Observable<void> {
    return this.http.post<void>(`/api/admin/users/${id}/reset-password`,
      { newPassword }, { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  remove(id: string, csrf: string): Observable<void> {
    return this.http.delete<void>(`/api/admin/users/${id}`,
      { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  listAssignments(projectId: string): Observable<Assignment[]> {
    return this.http.get<Assignment[]>(`/api/projects/${projectId}/assignments`);
  }

  assign(projectId: string, userId: string, csrf: string): Observable<Assignment> {
    return this.http.post<Assignment>(`/api/projects/${projectId}/assignments`,
      { userId }, { headers: { 'X-XSRF-TOKEN': csrf } });
  }

  unassign(projectId: string, userId: string, csrf: string): Observable<void> {
    return this.http.delete<void>(`/api/projects/${projectId}/assignments/${userId}`,
      { headers: { 'X-XSRF-TOKEN': csrf } });
  }
}
