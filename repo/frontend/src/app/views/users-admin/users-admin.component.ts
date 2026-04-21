import { Component, OnInit } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { AdminUser, UsersAdminService } from '../../services/users-admin.service';

@Component({
  selector: 'app-users-admin',
  template: `
    <section class="users-admin">
      <div class="header-row">
        <h2>Users</h2>
        <button type="button" class="btn-primary" (click)="toggleCreate()">
          {{ showCreate ? 'Cancel' : '+ New User' }}
        </button>
      </div>

      <form *ngIf="showCreate" class="create-form" (submit)="createUser($event)">
        <input type="text" [(ngModel)]="newUsername" name="username" placeholder="Username" required minlength="3"/>
        <input type="password" [(ngModel)]="newPassword" name="password" placeholder="Password (min 8)" required minlength="8"/>
        <select [(ngModel)]="newRole" name="role">
          <option value="VIEWER">Viewer</option>
          <option value="ADMIN">Admin</option>
        </select>
        <button type="submit" data-testid="users-create-submit">Create</button>
        <p *ngIf="createError" class="error">{{ createError }}</p>
      </form>

      <div *ngIf="state === 'loading'" data-testid="users-loading">Loading…</div>
      <div *ngIf="state === 'error'" data-testid="users-error">Unable to load users.</div>

      <table *ngIf="state === 'ok'" data-testid="users-table">
        <thead>
          <tr><th>Username</th><th>Role</th><th>Active</th><th>Locked</th><th>Actions</th></tr>
        </thead>
        <tbody>
          <tr *ngFor="let u of users" [attr.data-user-id]="u.id">
            <td>{{ u.username }}</td>
            <td>
              <select [value]="u.role" (change)="setRole(u, $any($event.target).value)">
                <option value="VIEWER">VIEWER</option>
                <option value="ADMIN">ADMIN</option>
              </select>
            </td>
            <td>
              <input type="checkbox" [checked]="u.active" (change)="setActive(u, $any($event.target).checked)"/>
            </td>
            <td>{{ u.locked ? 'LOCKED' : '—' }}</td>
            <td class="actions">
              <button type="button" class="small" *ngIf="u.locked" (click)="unlockUser(u)">Unlock</button>
              <button type="button" class="small" (click)="resetPassword(u)">Reset pw</button>
              <button type="button" class="small btn-danger" (click)="deleteUser(u)">Delete</button>
            </td>
          </tr>
        </tbody>
      </table>
      <p *ngIf="actionError" class="error" data-testid="users-action-error">{{ actionError }}</p>
    </section>
  `,
  styles: [`
    .users-admin { padding: 1rem; }
    .header-row { display: flex; justify-content: space-between; align-items: center; }
    table { width: 100%; border-collapse: collapse; margin-top: 0.5rem; font-size: 13px; }
    th, td { text-align: left; padding: 4px 8px; border-bottom: 1px solid #333; }
    .create-form { display: flex; gap: 6px; margin: 0.75rem 0; flex-wrap: wrap; }
    .create-form input, .create-form select { padding: 4px 8px; background: #1a1a1a;
      border: 1px solid #444; color: inherit; border-radius: 2px; }
    .btn-primary { padding: 4px 12px; background: #1a6fa0; color: #fff; border: none; border-radius: 2px; cursor: pointer; }
    .btn-danger { background: #8b1a1a; color: #fff; border: none; border-radius: 2px; cursor: pointer; }
    .actions { display: flex; gap: 4px; }
    .small { padding: 2px 6px; font-size: 11px; }
    .error { color: #ff6b6b; font-size: 12px; margin: 0.25rem 0; }
  `]
})
export class UsersAdminComponent implements OnInit {

  state: 'loading' | 'ok' | 'error' = 'loading';
  users: AdminUser[] = [];

  showCreate = false;
  newUsername = '';
  newPassword = '';
  newRole = 'VIEWER';
  createError: string | null = null;
  actionError: string | null = null;

  constructor(private readonly service: UsersAdminService) {}

  ngOnInit(): void { this.reload(); }

  reload(): void {
    this.state = 'loading';
    this.service.list().subscribe({
      next: u => { this.users = u; this.state = 'ok'; },
      error: () => (this.state = 'error')
    });
  }

  toggleCreate(): void {
    this.showCreate = !this.showCreate;
    this.createError = null;
  }

  createUser(event: Event): void {
    event.preventDefault();
    if (!this.newUsername || this.newPassword.length < 8) return;
    this.createError = null;
    this.service.create(
      { username: this.newUsername, password: this.newPassword, role: this.newRole },
      this.csrf()
    ).subscribe({
      next: () => {
        this.newUsername = '';
        this.newPassword = '';
        this.newRole = 'VIEWER';
        this.showCreate = false;
        this.reload();
      },
      error: (e: HttpErrorResponse) => (this.createError = e.error?.message ?? 'Create failed.')
    });
  }

  setRole(user: AdminUser, role: string): void {
    this.service.update(user.id, { role }, this.csrf()).subscribe({
      next: updated => Object.assign(user, updated),
      error: (e: HttpErrorResponse) => (this.actionError = e.error?.message ?? 'Update failed.')
    });
  }

  setActive(user: AdminUser, active: boolean): void {
    this.service.update(user.id, { active }, this.csrf()).subscribe({
      next: updated => Object.assign(user, updated),
      error: (e: HttpErrorResponse) => {
        this.actionError = e.error?.message ?? 'Update failed.';
        user.active = !active;
      }
    });
  }

  unlockUser(user: AdminUser): void {
    this.service.unlock(user.id, this.csrf()).subscribe({
      next: updated => Object.assign(user, updated),
      error: (e: HttpErrorResponse) => (this.actionError = e.error?.message ?? 'Unlock failed.')
    });
  }

  resetPassword(user: AdminUser): void {
    const pw = prompt(`New password for ${user.username} (min 8 chars):`);
    if (!pw || pw.length < 8) return;
    this.service.resetPassword(user.id, pw, this.csrf()).subscribe({
      next: () => (this.actionError = null),
      error: (e: HttpErrorResponse) => (this.actionError = e.error?.message ?? 'Reset failed.')
    });
  }

  deleteUser(user: AdminUser): void {
    if (!confirm(`Delete user "${user.username}"? This cannot be undone.`)) return;
    this.service.remove(user.id, this.csrf()).subscribe({
      next: () => (this.users = this.users.filter(u => u.id !== user.id)),
      error: (e: HttpErrorResponse) => (this.actionError = e.error?.message ?? 'Delete failed.')
    });
  }

  private csrf(): string {
    const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }
}
