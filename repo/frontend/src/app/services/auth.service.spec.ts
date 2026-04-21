import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { AuthService, SessionPayload } from './auth.service';

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HttpClientTestingModule], providers: [AuthService] });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  const sample: SessionPayload = {
    userId: 'u-1', username: 'alice', role: 'ADMIN', sessionExpiresAt: '2026-04-20T13:00:00Z'
  };

  it('login posts credentials and updates currentUser$', (done) => {
    const seen: (SessionPayload | null)[] = [];
    service.currentUser$.subscribe(v => seen.push(v));

    service.login('alice', 'pw').subscribe(session => {
      expect(session.username).toBe('alice');
      expect(service.snapshot()).toEqual(sample);
      expect(seen[seen.length - 1]).toEqual(sample);
      done();
    });

    const req = httpMock.expectOne('/api/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ username: 'alice', password: 'pw' });
    req.flush(sample);
  });

  it('login maps 401 invalid_credentials to a typed LoginError', (done) => {
    service.login('alice', 'wrong').subscribe({
      next: () => fail('expected error'),
      error: err => {
        expect(err.code).toBe('invalid_credentials');
        expect(err.status).toBe(401);
        expect(service.snapshot()).toBeNull();
        done();
      }
    });
    httpMock.expectOne('/api/auth/login').flush(
      { error: 'invalid_credentials', message: 'Invalid username or password' },
      { status: 401, statusText: 'Unauthorized' });
  });

  it('login maps 423 account_locked to a typed LoginError', (done) => {
    service.login('alice', 'pw').subscribe({
      next: () => fail('expected error'),
      error: err => {
        expect(err.code).toBe('account_locked');
        expect(err.status).toBe(423);
        done();
      }
    });
    httpMock.expectOne('/api/auth/login').flush(
      { error: 'account_locked', message: 'Account is temporarily locked' },
      { status: 423, statusText: 'Locked' });
  });

  it('login maps 400 validation_failed', (done) => {
    service.login('', '').subscribe({
      next: () => fail(),
      error: err => {
        expect(err.code).toBe('validation_failed');
        done();
      }
    });
    httpMock.expectOne('/api/auth/login').flush(
      { error: 'validation_failed', message: 'missing fields' },
      { status: 400, statusText: 'Bad Request' });
  });

  it('login falls back to "unknown" for malformed error body', (done) => {
    service.login('alice', 'pw').subscribe({
      next: () => fail(),
      error: err => {
        expect(err.code).toBe('unknown');
        done();
      }
    });
    httpMock.expectOne('/api/auth/login').flush('plain text failure',
      { status: 500, statusText: 'Server Error' });
  });

  it('logout posts, clears currentUser$, and swallows server errors', (done) => {
    // Seed a session first.
    service.login('alice', 'pw').subscribe(() => {
      service.logout().subscribe(() => {
        expect(service.snapshot()).toBeNull();
        done();
      });
      // The logout POST is what we're stubbing — flush with a 500 to prove
      // the client still clears local state.
      const req = httpMock.expectOne('/api/auth/logout');
      expect(req.request.method).toBe('POST');
      req.flush('boom', { status: 500, statusText: 'Server Error' });
    });
    httpMock.expectOne('/api/auth/login').flush(sample);
  });

  it('refreshSession hydrates currentUser$ on 200', (done) => {
    service.refreshSession().subscribe(s => {
      expect(s).toEqual(sample);
      expect(service.snapshot()).toEqual(sample);
      done();
    });
    const req = httpMock.expectOne('/api/auth/session');
    expect(req.request.method).toBe('GET');
    req.flush(sample);
  });

  it('refreshSession clears currentUser$ on 401', (done) => {
    service.refreshSession().subscribe(s => {
      expect(s).toBeNull();
      expect(service.snapshot()).toBeNull();
      done();
    });
    httpMock.expectOne('/api/auth/session').flush(
      { error: 'unauthenticated', message: 'No active session' },
      { status: 401, statusText: 'Unauthorized' });
  });

  it('changePassword posts the payload to /api/auth/change-password', (done) => {
    service.changePassword('old', 'new-password').subscribe(() => done());
    const req = httpMock.expectOne('/api/auth/change-password');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ currentPassword: 'old', newPassword: 'new-password' });
    req.flush({});
  });
});
