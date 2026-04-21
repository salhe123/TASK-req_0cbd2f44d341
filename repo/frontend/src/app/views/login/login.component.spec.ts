import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { ReactiveFormsModule } from '@angular/forms';
import { By } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { LoginComponent } from './login.component';
import { AuthService, SessionPayload } from '../../services/auth.service';

describe('LoginComponent', () => {
  let fixture: ComponentFixture<LoginComponent>;
  let component: LoginComponent;
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReactiveFormsModule, HttpClientTestingModule, RouterTestingModule],
      declarations: [LoginComponent],
      providers: [AuthService]
    }).compileComponents();
    fixture = TestBed.createComponent(LoginComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    fixture.detectChanges();
  });

  afterEach(() => httpMock.verify());

  function setInput(testid: string, value: string) {
    const el = fixture.debugElement.query(By.css(`[data-testid="${testid}"]`)).nativeElement as HTMLInputElement;
    el.value = value;
    el.dispatchEvent(new Event('input'));
  }

  function submit() {
    const btn = fixture.debugElement.query(By.css('[data-testid="login-submit"]')).nativeElement as HTMLButtonElement;
    btn.click();
    fixture.detectChanges();
  }

  it('renders the form with accessible testid handles', () => {
    expect(fixture.debugElement.query(By.css('[data-testid="login-username"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="login-password"]'))).not.toBeNull();
    expect(fixture.debugElement.query(By.css('[data-testid="login-submit"]'))).not.toBeNull();
  });

  it('submit button is disabled until both fields are filled', () => {
    const btn = fixture.debugElement.query(By.css('[data-testid="login-submit"]')).nativeElement as HTMLButtonElement;
    expect(btn.disabled).toBeTrue();
    setInput('login-username', 'alice');
    fixture.detectChanges();
    expect(btn.disabled).toBeTrue();
    setInput('login-password', 'pw');
    fixture.detectChanges();
    expect(btn.disabled).toBeFalse();
  });

  it('admins land on /admin after a successful sign-in', fakeAsync(() => {
    const navSpy = spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));
    const payload: SessionPayload = {
      userId: 'u-1', username: 'alice', role: 'ADMIN', sessionExpiresAt: 'future'
    };
    const received: SessionPayload[] = [];
    component.loggedIn.subscribe(s => received.push(s));

    setInput('login-username', 'alice');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();

    const req = httpMock.expectOne('/api/auth/login');
    expect(req.request.body).toEqual({ username: 'alice', password: 'pw' });
    req.flush(payload);
    tick();
    fixture.detectChanges();

    expect(component.submitting).toBeFalse();
    expect(component.errorMessage).toBeNull();
    expect(received).toEqual([payload]);
    // Role-specific landing: admins go to the governance dashboard.
    expect(navSpy).toHaveBeenCalledWith('/admin');
  }));

  it('viewers land on /projects after a successful sign-in', fakeAsync(() => {
    const navSpy = spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));
    setInput('login-username', 'viewer');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();
    httpMock.expectOne('/api/auth/login').flush({
      userId: 'u-2', username: 'viewer', role: 'VIEWER', sessionExpiresAt: 'x'
    });
    tick(); fixture.detectChanges();
    expect(navSpy).toHaveBeenCalledWith('/projects');
  }));

  it('honors a custom redirectTo input after successful login', fakeAsync(() => {
    const navSpy = spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));
    component.redirectTo = '/admin/dashboard';
    setInput('login-username', 'alice');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();
    httpMock.expectOne('/api/auth/login').flush({
      userId: 'u', username: 'alice', role: 'ADMIN', sessionExpiresAt: 'x'
    });
    tick(); fixture.detectChanges();
    expect(navSpy).toHaveBeenCalledWith('/admin/dashboard');
  }));

  it('shows a friendly message on 401 invalid_credentials and does not emit loggedIn', fakeAsync(() => {
    let emitted = false;
    component.loggedIn.subscribe(() => (emitted = true));

    setInput('login-username', 'alice');
    setInput('login-password', 'wrong');
    fixture.detectChanges();
    submit();

    httpMock.expectOne('/api/auth/login').flush(
      { error: 'invalid_credentials', message: 'Invalid username or password' },
      { status: 401, statusText: 'Unauthorized' });
    tick();
    fixture.detectChanges();

    expect(component.submitting).toBeFalse();
    expect(emitted).toBeFalse();
    const errorEl = fixture.debugElement.query(By.css('[data-testid="login-error"]')).nativeElement as HTMLElement;
    expect(errorEl.textContent).toContain('Username or password is incorrect');
  }));

  it('shows an account-locked message on 423 account_locked', fakeAsync(() => {
    setInput('login-username', 'alice');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();

    httpMock.expectOne('/api/auth/login').flush(
      { error: 'account_locked', message: 'Account is temporarily locked' },
      { status: 423, statusText: 'Locked' });
    tick();
    fixture.detectChanges();

    const errorEl = fixture.debugElement.query(By.css('[data-testid="login-error"]')).nativeElement as HTMLElement;
    expect(errorEl.textContent).toContain('Account is temporarily locked');
  }));

  it('shows fallback copy on unexpected server error', fakeAsync(() => {
    setInput('login-username', 'alice');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();

    httpMock.expectOne('/api/auth/login').flush('boom',
      { status: 500, statusText: 'Server Error' });
    tick();
    fixture.detectChanges();

    const errorEl = fixture.debugElement.query(By.css('[data-testid="login-error"]')).nativeElement as HTMLElement;
    expect(errorEl.textContent?.length ?? 0).toBeGreaterThan(0);
    expect(errorEl.textContent).not.toContain('undefined');
  }));

  it('submit() guards against invalid form state and issues no HTTP request', () => {
    let emitted = false;
    component.loggedIn.subscribe(() => (emitted = true));
    // form is empty → .invalid is true → submit() must short-circuit.
    component.submit();
    fixture.detectChanges();
    expect(emitted).toBeFalse();
    expect(component.errorMessage).not.toBeNull();
    expect(component.errorMessage).toContain('required');
    httpMock.expectNone('/api/auth/login');
  });

  it('disables the submit button while the request is in flight', fakeAsync(() => {
    // Stub navigation: login succeeds and the component routes to /admin,
    // which has no Router registration in this isolated spec.
    spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));
    setInput('login-username', 'alice');
    setInput('login-password', 'pw');
    fixture.detectChanges();
    submit();
    expect(component.submitting).toBeTrue();
    const btn = fixture.debugElement.query(By.css('[data-testid="login-submit"]')).nativeElement as HTMLButtonElement;
    expect(btn.disabled).toBeTrue();

    httpMock.expectOne('/api/auth/login').flush({
      userId: 'u', username: 'alice', role: 'ADMIN', sessionExpiresAt: 'x'
    });
    tick();
    fixture.detectChanges();
    expect(btn.disabled).toBeFalse();
  }));
});
