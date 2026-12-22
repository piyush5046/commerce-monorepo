import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AccountService } from '../services/account.service';

@Component({
  selector: 'app-forgot-password',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <h2>Reset your password</h2>
    <p>Enter your account email. If it is registered, we will send a reset link.</p>
    <form (ngSubmit)="submit()" style="display:flex; flex-direction:column; gap:10px; max-width:320px;">
      <label>Email <input type="email" name="email" [(ngModel)]="email" required /></label>
      <button type="submit" [disabled]="submitting()">Send reset link</button>
    </form>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert" style="color:#b91c1c;">{{ error() }}</p> }
    <p><a routerLink="/login">Back to login</a></p>
  `,
})
export class ForgotPasswordComponent {
  private readonly accountService = inject(AccountService);
  email = '';
  readonly submitting = signal(false);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  submit(): void {
    this.submitting.set(true);
    this.message.set(null);
    this.error.set(null);
    this.accountService.requestPasswordReset(this.email).subscribe({
      next: () => {
        this.message.set('If an account exists for that email, a reset link will arrive shortly.');
        this.submitting.set(false);
      },
      error: () => {
        this.error.set('Could not submit the request. Please try again later.');
        this.submitting.set(false);
      },
    });
  }
}
