import { Component, OnInit } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService, SessionPayload } from './services/auth.service';

@Component({
  selector: 'app-root',
  template: `
    <header class="app-bar">
      <h1>{{ title }}</h1>
      <nav class="app-nav">
        <ng-container *ngIf="user; else guest">
          <ng-container *ngIf="user.role === 'ADMIN'">
            <a routerLink="/admin" data-testid="nav-admin">Dashboard</a>
          </ng-container>
          <a routerLink="/projects" data-testid="nav-projects">Projects</a>
          <a routerLink="/search" data-testid="nav-search">Search</a>
          <ng-container *ngIf="user.role === 'ADMIN'">
            <a routerLink="/admin/users" data-testid="nav-users">Users</a>
            <a routerLink="/admin/audit" data-testid="nav-audit">Audit</a>
          </ng-container>
          <span data-testid="nav-user">{{ user.username }} ({{ user.role }})</span>
          <button type="button" data-testid="nav-logout" (click)="logout()">Logout</button>
        </ng-container>
        <ng-template #guest>
          <span data-testid="nav-guest">Not signed in</span>
        </ng-template>
      </nav>
    </header>
    <main class="app-shell">
      <router-outlet></router-outlet>
    </main>
  `,
  styles: [`
    .app-bar { display: flex; justify-content: space-between; align-items: center;
               padding: 0.5rem 1rem; background: #252525; border-bottom: 1px solid #333; }
    .app-bar h1 { margin: 0; font-size: 1rem; }
    .app-nav { display: flex; gap: 0.75rem; align-items: center; font-size: 12px; }
    .app-nav a { color: #58a6ff; text-decoration: none; }
    .app-nav a:hover { text-decoration: underline; }
    .app-nav button { background: #3a3a3a; color: #eee; border: 1px solid #555; padding: 2px 8px; }
    .app-shell { padding: 1rem; }
  `]
})
export class AppComponent implements OnInit {
  title = 'Construction Drawing Viewer';
  user: SessionPayload | null = null;

  constructor(private readonly auth: AuthService, private readonly router: Router) {}

  ngOnInit(): void {
    this.auth.currentUser$.subscribe(u => (this.user = u));
    // Hydrate from server in case a session cookie is already present
    // (e.g. deep link or page refresh).
    this.auth.refreshSession().subscribe();
  }

  logout(): void {
    this.auth.logout().subscribe(() => this.router.navigateByUrl('/login'));
  }
}
