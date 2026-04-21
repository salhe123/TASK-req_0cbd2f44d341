import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { By } from '@angular/platform-browser';
import { AppComponent } from './app.component';
import { AuthService, SessionPayload } from './services/auth.service';

describe('AppComponent', () => {
  let fixture: ComponentFixture<AppComponent>;
  let component: AppComponent;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [HttpClientTestingModule, RouterTestingModule],
      declarations: [AppComponent],
      providers: [AuthService]
    }).compileComponents();
    fixture = TestBed.createComponent(AppComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => httpMock.verify());

  it('shows guest banner when no active session', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne('/api/auth/session').flush(
      { error: 'unauthenticated', message: 'no' },
      { status: 401, statusText: 'Unauthorized' });
    tick();
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('[data-testid="nav-guest"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="nav-user"]'))).toBeNull();
  }));

  it('shows user banner and logout button after a successful session refresh', fakeAsync(() => {
    const session: SessionPayload = {
      userId: 'u', username: 'alice', role: 'ADMIN', sessionExpiresAt: 'future'
    };
    fixture.detectChanges();
    httpMock.expectOne('/api/auth/session').flush(session);
    tick();
    fixture.detectChanges();

    const userBadge = fixture.debugElement.query(By.css('[data-testid="nav-user"]'))
      .nativeElement as HTMLElement;
    expect(userBadge.textContent).toContain('alice');
    expect(userBadge.textContent).toContain('ADMIN');
    expect(fixture.debugElement.query(By.css('[data-testid="nav-logout"]'))).not.toBeNull();
  }));

  it('logout button calls AuthService.logout and navigates to /login', fakeAsync(() => {
    const navSpy = spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));
    const session: SessionPayload = {
      userId: 'u', username: 'alice', role: 'ADMIN', sessionExpiresAt: 'future'
    };
    fixture.detectChanges();
    httpMock.expectOne('/api/auth/session').flush(session);
    tick(); fixture.detectChanges();

    component.logout();
    const logoutReq = httpMock.expectOne('/api/auth/logout');
    expect(logoutReq.request.method).toBe('POST');
    logoutReq.flush({});
    tick();
    expect(navSpy).toHaveBeenCalledWith('/login');
  }));
});
