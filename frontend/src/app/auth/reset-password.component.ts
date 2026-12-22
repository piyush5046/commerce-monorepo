import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AccountService } from '../services/account.service';

@Component({
  selector: 'app-reset-password',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <h2>Choose a new password</h2>
    @if (!token) {
      <p role="alert">This reset link is incomplete. Request a new one.</p>
      <a routerLink="/forgot-password">Request another link</a>
    } @else {
      <form (ngSubmit)="submit()" style="display:flex; flex-direction:column; gap:10px; max-width:320px;">
        <label>
          New password (at least 8 characters)
          <input type="password" name="password" [(ngModel)]="password" minlength="8" maxlength="100" required />
        </label>
        <label>
          Confirm new password
          <input type="password" name="confirmPassword" [(ngModel)]="confirmPassword" required />
        </label>
        <button type="submit" [disabled]="submitting()">Save new password</button>
      </form>
    }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert" style="color:#b91c1c;">{{ error() }}</p> }
    <p><a routerLink="/login">Back to login</a></p>
  `,
})
export class ResetPasswordComponent {
  private readonly accountService = inject(AccountService);
  readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token') ?? '';
  password = '';
  confirmPassword = '';
  readonly submitting = signal(false);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  submit(): void {
    this.message.set(null);
    this.error.set(null);
    if (this.password !== this.confirmPassword) {
      this.error.set('The passwords do not match.');
      return;
    }
    this.submitting.set(true);
    this.accountService.completePasswordReset(this.token, this.password).subscribe({
      next: () => {
        this.message.set('Password updated. You can now sign in.');
        this.submitting.set(false);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'This reset link is invalid or expired.');
        this.submitting.set(false);
      },
    });
  }
}
