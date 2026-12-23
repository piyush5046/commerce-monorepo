import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AccountService } from '../services/account.service';
import { AuthService } from '../auth/auth.service';
import { AccountProfile } from '../models/account.model';

@Component({
  selector: 'app-account',
  standalone: true,
  imports: [DatePipe, FormsModule],
  template: `
    <h2>Account</h2>
    @if (error()) { <p role="alert" style="color:#b91c1c;">{{ error() }}</p> }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (profile(); as account) {
      <p>Email: {{ account.email }} ({{ account.emailVerified ? 'verified' : 'not yet verified' }})</p>
      @if (!account.emailVerified) {
        <p>Confirm a guest order claim from its emailed link to verify this email address.</p>
      }
      <p>Account type: {{ account.role }}</p>
      <p>Member since: {{ account.createdAt | date:'mediumDate' }}</p>

      <h3>Profile</h3>
      <form (ngSubmit)="saveProfile()" style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
        <label>
          Name
          <input name="displayName" [(ngModel)]="displayName" maxlength="100" required />
        </label>
        <button type="submit" [disabled]="saving()">Save profile</button>
      </form>

      <h3>Change password</h3>
      <form (ngSubmit)="changePassword()" style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
        <label>
          Current password
          <input type="password" name="currentPassword" [(ngModel)]="currentPassword" required />
        </label>
        <label>
          New password (at least 8 characters)
          <input type="password" name="newPassword" [(ngModel)]="newPassword" minlength="8" maxlength="100" required />
        </label>
        <label>
          Confirm new password
          <input type="password" name="confirmPassword" [(ngModel)]="confirmPassword" required />
        </label>
        <button type="submit" [disabled]="saving()">Change password</button>
      </form>
    }
  `,
})
export class AccountComponent implements OnInit {
  private readonly accountService = inject(AccountService);
  private readonly auth = inject(AuthService);
  readonly profile = signal<AccountProfile | null>(null);
  displayName = '';
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly saving = signal(false);
  currentPassword = '';
  newPassword = '';
  confirmPassword = '';
  ngOnInit(): void {
    this.loadProfile();
  }

  saveProfile(): void {
    this.saving.set(true);
    this.clearFeedback();
    this.accountService.updateProfile(this.displayName).subscribe({
      next: profile => {
        this.profile.set(profile);
        this.displayName = profile.displayName;
        this.message.set('Profile updated.');
        this.saving.set(false);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not update your profile.');
        this.saving.set(false);
      },
    });
  }

  changePassword(): void {
    this.clearFeedback();
    if (this.newPassword !== this.confirmPassword) {
      this.error.set('The new passwords do not match.');
      return;
    }
    this.saving.set(true);
    this.accountService.changePassword(this.currentPassword, this.newPassword).subscribe({
      next: response => {
        this.auth.acceptAuthResponse(response);
        this.currentPassword = '';
        this.newPassword = '';
        this.confirmPassword = '';
        this.message.set('Password changed. Other active sessions have been signed out.');
        this.saving.set(false);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not change your password.');
        this.saving.set(false);
      },
    });
  }

  private loadProfile(): void {
    this.accountService.getProfile().subscribe({
      next: profile => {
        this.profile.set(profile);
        this.displayName = profile.displayName;
      },
      error: error => this.error.set(error.error?.message ?? 'Could not load your account.'),
    });
  }

  private clearFeedback(): void {
    this.error.set(null);
    this.message.set(null);
  }
}
