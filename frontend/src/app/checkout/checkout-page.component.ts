import { Component, inject } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { CheckoutComponent } from './checkout.component';
import { GuestCheckoutComponent } from './guest-checkout.component';

@Component({
  selector: 'app-checkout-page',
  standalone: true,
  imports: [CheckoutComponent, GuestCheckoutComponent],
  template: `
    @if (auth.isAuthenticated()) {
      <app-checkout />
    } @else {
      <app-guest-checkout />
    }
  `,
})
export class CheckoutPageComponent {
  readonly auth = inject(AuthService);
}
