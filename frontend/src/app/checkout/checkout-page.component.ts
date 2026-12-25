import { Component, computed, inject } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { CheckoutComponent } from './checkout.component';
import { GuestCheckoutComponent } from './guest-checkout.component';
import { CartService } from '../services/cart.service';
import { RecommendationsComponent } from '../catalog/recommendations.component';

@Component({
  selector: 'app-checkout-page',
  standalone: true,
  imports: [CheckoutComponent, GuestCheckoutComponent, RecommendationsComponent],
  template: `
    @if (auth.isAuthenticated()) {
      <app-checkout />
    } @else {
      <app-guest-checkout />
    }
    @if (cartProductIds().length) {
      <app-recommendations mode="together" [productIds]="cartProductIds()" />
    }
  `,
})
export class CheckoutPageComponent {
  readonly auth = inject(AuthService);
  private readonly cart = inject(CartService);
  readonly cartProductIds = computed(() => this.cart.items().map(item => item.productId));
}
