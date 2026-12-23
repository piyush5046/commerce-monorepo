import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AccountService } from '../services/account.service';

@Component({
  selector: 'app-claim-guest-order',
  standalone: true,
  imports: [RouterLink],
  template: `
    <h2>Confirm guest order claim</h2>
    @if (working()) {
      <p>Confirming your email and adding the order to your account...</p>
    }
    @if (message()) {
      <p role="status">{{ message() }}</p>
    }
    @if (error()) {
      <p role="alert" style="color:#b91c1c;">{{ error() }}</p>
    }
    <p><a routerLink="/login">Sign in</a></p>
  `,
})
export class ClaimGuestOrderComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly account = inject(AccountService);
  readonly working = signal(false);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    const token = this.route.snapshot.queryParamMap.get('token') ?? '';
    if (!token) {
      this.error.set('This confirmation link is incomplete.');
      return;
    }
    this.working.set(true);
    this.account.completeGuestOrderClaim(token).subscribe({
      next: () => {
        this.working.set(false);
        this.message.set('Order added. Opening your order history...');
        this.router.navigate(['/orders']);
      },
      error: (error) => {
        this.working.set(false);
        this.error.set(error.error?.message ?? 'This confirmation link is invalid or expired.');
      },
    });
  }
}
