import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { of } from 'rxjs';
import { GuestCheckoutComponent } from './guest-checkout.component';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';

describe('GuestCheckoutComponent', () => {
  it('quotes and places an order with the guest cart and saves its tracking token', async () => {
    sessionStorage.clear();
    const items = signal([
      {
        productId: 7,
        sku: 'GUEST-7',
        name: 'Guest item',
        price: 20,
        quantity: 2,
        availableStock: 5,
      },
    ]);
    const cart = {
      items,
      subtotal: computed(() => items().reduce((sum, item) => sum + item.price * item.quantity, 0)),
      removeItem: vi.fn(),
      clear: vi.fn(),
      quoteGuestCheckout: vi.fn(() =>
        of({
          currency: 'USD',
          subtotalAmount: 40,
          discountAmount: 0,
          shippingAmount: 0,
          taxAmount: 0,
          taxRate: 0,
          couponCode: null,
          totalAmount: 40,
          shippingOptionCode: 'STANDARD',
          shippingOptions: [],
        }),
      ),
      guestCheckout: vi.fn(() =>
        of({
          order: { id: 21, orderNumber: 'ORD-21' },
          accessToken: 'guest-access-token',
        }),
      ),
      getGuestOrder: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [GuestCheckoutComponent],
      providers: [
        { provide: CartService, useValue: cart },
        { provide: PaymentService, useValue: {} },
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: of(convertToParamMap({})) },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(GuestCheckoutComponent);
    const component = fixture.componentInstance;
    const giftCheckout = TestBed.inject(GiftRegistryCheckoutService);
    giftCheckout.queueClaim('guest-gift-token', 7, 2);
    component.email.set('guest@example.com');
    component.address.set({
      recipientName: 'Taylor Customer',
      phone: '555-0100',
      addressLine1: '123 Main Street',
      addressLine2: '',
      city: 'Springfield',
      region: 'CA',
      postalCode: '90210',
      country: 'US',
    });

    component.quote();
    expect(component.quoteResult()?.totalAmount).toBe(40);
    component.placeOrder();

    expect(cart.guestCheckout).toHaveBeenCalledWith(
      expect.objectContaining({
        email: 'guest@example.com',
        items: [{ productId: 7, quantity: 2 }],
        giftReservationTokens: ['guest-gift-token'],
        quotedTotalAmount: 40,
        quotedCurrency: 'USD',
      }),
      expect.any(String),
    );
    expect(sessionStorage.getItem('guest-order-21')).toBe('guest-access-token');
    expect(cart.clear).toHaveBeenCalled();
    expect(giftCheckout.tokensForCart(items())).toEqual([]);
    fixture.destroy();
    sessionStorage.clear();
  });
});
