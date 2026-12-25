import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { CartItem } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { RecommendationService } from '../services/recommendation.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { CheckoutComponent } from './checkout.component';
import { CheckoutPageComponent } from './checkout-page.component';
import { GuestCheckoutComponent } from './guest-checkout.component';

@Component({ selector: 'app-checkout', standalone: true, template: '' })
class StubCheckoutComponent {}

@Component({ selector: 'app-guest-checkout', standalone: true, template: '' })
class StubGuestCheckoutComponent {}

describe('CheckoutPageComponent recommendations', () => {
  it('updates recommendations when the guest or signed-in cart changes', () => {
    const items = signal<CartItem[]>([
      { productId: 7, sku: 'A', name: 'A', price: 10, quantity: 1 },
    ]);
    const together = vi.fn().mockReturnValue(of({ source: 'POPULAR', products: [] }));
    TestBed.configureTestingModule({
      imports: [CheckoutPageComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { isAuthenticated: () => false, token: () => null } },
        { provide: CartService, useValue: { items } },
        { provide: RecommendationService, useValue: { together } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
      ],
    }).overrideComponent(CheckoutPageComponent, {
      remove: { imports: [CheckoutComponent, GuestCheckoutComponent] },
      add: { imports: [StubCheckoutComponent, StubGuestCheckoutComponent] },
    });
    const fixture = TestBed.createComponent(CheckoutPageComponent);
    fixture.detectChanges();
    expect(together).toHaveBeenLastCalledWith([7]);

    items.set([{ productId: 9, sku: 'B', name: 'B', price: 20, quantity: 1 }]);
    fixture.detectChanges();
    expect(together).toHaveBeenLastCalledWith([9]);

    items.set([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-recommendations')).toBeNull();
  });
});
