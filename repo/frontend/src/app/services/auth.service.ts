import { Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { BehaviorSubject, Observable, of, throwError } from 'rxjs';
import { catchError, tap } from 'rxjs/operators';

export type Role = 'ADMIN' | 'VIEWER';

export interface SessionPayload {
  userId: string;
  username: string;
  role: Role;
  sessionExpiresAt: string;
}

export interface LoginError {
  code: 'invalid_credentials' | 'account_locked' | 'validation_failed' | 'unknown';
  message: string;
  status: number;
}

@Injectable({ providedIn: 'root' })
export class AuthService {

  private readonly currentUserSubject = new BehaviorSubject<SessionPayload | null>(null);
  readonly currentUser$ = this.currentUserSubject.asObservable();

  constructor(private readonly http: HttpClient) {}

  login(username: string, password: string): Observable<SessionPayload> {
    return this.http.post<SessionPayload>('/api/auth/login', { username, password }).pipe(
      tap(session => this.currentUserSubject.next(session)),
      catchError((err: HttpErrorResponse) => throwError(() => this.mapLoginError(err)))
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>('/api/auth/logout', {}).pipe(
      tap(() => this.currentUserSubject.next(null)),
      catchError(() => {
        // Even if the server errors, clear local state so the SPA doesn't
        // keep a stale session.
        this.currentUserSubject.next(null);
        return of(void 0);
      })
    );
  }

  refreshSession(): Observable<SessionPayload | null> {
    return this.http.get<SessionPayload>('/api/auth/session').pipe(
      tap(session => this.currentUserSubject.next(session)),
      catchError(() => {
        this.currentUserSubject.next(null);
        return of(null);
      })
    );
  }

  changePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.http.post<void>('/api/auth/change-password', { currentPassword, newPassword });
  }

  snapshot(): SessionPayload | null {
    return this.currentUserSubject.value;
  }

  private mapLoginError(err: HttpErrorResponse): LoginError {
    const body = err.error && typeof err.error === 'object' ? err.error : {};
    const code = typeof body['error'] === 'string' ? body['error'] : 'unknown';
    const message = typeof body['message'] === 'string' ? body['message'] : err.message;
    return {
      code: this.knownCode(code),
      message,
      status: err.status
    };
  }

  private knownCode(value: string): LoginError['code'] {
    return value === 'invalid_credentials'
      || value === 'account_locked'
      || value === 'validation_failed'
      ? value
      : 'unknown';
  }
}
