import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from './auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <h2>Login</h2>

    <form (ngSubmit)="onSubmit()" style="display:flex; flex-direction:column; gap:10px; max-width:320px;">
      <label>
        Email
        <input type="email" name="email" [(ngModel)]="email" required />
      </label>

      <label>
        Password
        <input type="password" name="password" [(ngModel)]="password" required />
      </label>

      <button type="submit" [disabled]="submitting()">
        {{ submitting() ? 'Signing in...' : 'Login' }}
      </button>
    </form>

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }

    <p>Need an account? <a routerLink="/register">Register</a></p>
    <p><a routerLink="/forgot-password">Forgot your password?</a></p>
  `,
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  email = '';
  password = '';
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);

  onSubmit(): void {
    this.submitting.set(true);
    this.errorMessage.set(null);

    this.auth.login(this.email, this.password).subscribe({
      next: () => {
        this.submitting.set(false);
        this.router.navigate(['/']);
      },
      error: (err) => {
        this.submitting.set(false);
        this.errorMessage.set(err?.error?.message ?? 'Invalid email or password.');
      },
    });
  }
}