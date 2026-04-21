import { Component, EventEmitter, Input, Output } from '@angular/core';
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService, LoginError, SessionPayload } from '../../services/auth.service';

@Component({
  selector: 'app-login',
  template: `
    <form class="login" [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <h2>Sign in</h2>
      <label>
        Username
        <input type="text" formControlName="username" data-testid="login-username" autocomplete="username"/>
      </label>
      <label>
        Password
        <input type="password" formControlName="password" data-testid="login-password" autocomplete="current-password"/>
      </label>
      <button type="submit" data-testid="login-submit" [disabled]="submitting || form.invalid">
        {{ submitting ? 'Signing in…' : 'Sign in' }}
      </button>
      <p *ngIf="errorMessage" class="error" data-testid="login-error" role="alert">
        {{ errorMessage }}
      </p>
    </form>
  `,
  styles: [`
    .login { display: grid; gap: 0.5rem; max-width: 280px; }
    .login label { display: flex; flex-direction: column; font-size: 12px; gap: 2px; }
    .login button { padding: 0.4rem 0.8rem; }
    .error { color: #ff6b6b; font-size: 12px; }
  `]
})
export class LoginComponent {

  /**
   * Optional explicit redirect target — if a caller wants the login page
   * to send the user somewhere specific regardless of role (e.g. a deep
   * link captured before sign-in), set this input. Leave blank (the
   * default) for role-based routing: admins → /admin, viewers → /projects.
   */
  @Input() redirectTo = '';
  @Output() readonly loggedIn = new EventEmitter<SessionPayload>();

  readonly form: FormGroup;
  submitting = false;
  errorMessage: string | null = null;

  constructor(private readonly fb: FormBuilder,
              private readonly auth: AuthService,
              private readonly router: Router) {
    this.form = this.fb.group({
      username: ['', [Validators.required]],
      password: ['', [Validators.required]]
    });
  }

  submit(): void {
    this.errorMessage = null;
    if (this.form.invalid) {
      this.errorMessage = 'Username and password are required.';
      return;
    }
    this.submitting = true;
    const { username, password } = this.form.value;
    this.auth.login(username, password).subscribe({
      next: session => {
        this.submitting = false;
        this.loggedIn.emit(session);
        const target = this.redirectTo
          || (session.role === 'ADMIN' ? '/admin' : '/projects');
        this.router.navigateByUrl(target);
      },
      error: (err: LoginError) => {
        this.submitting = false;
        this.errorMessage = this.mapError(err);
      }
    });
  }

  private mapError(err: LoginError): string {
    switch (err.code) {
      case 'invalid_credentials': return 'Username or password is incorrect.';
      case 'account_locked':      return 'Account is temporarily locked. Try again later.';
      case 'validation_failed':   return 'Username and password are required.';
      default:                    return err.message || 'Sign-in failed. Please try again.';
    }
  }
}
