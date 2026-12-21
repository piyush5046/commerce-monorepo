import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { CartItem, OrderResponse } from '../models/order.model';
import { CheckoutComponent } from './checkout.component';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { ShippingAddressService } from '../services/shipping-address.service';

describe('CheckoutComponent', () => {
  it('requires review when refreshed cart details change, then checks out with the selected address', async () => {
    const cartItem: CartItem = {
      productId: 7,
      sku: 'CHECKOUT-7',
      name: 'Checkout item',
      price: 10,
      quantity: 2,
      availableStock: 5,
    };
    const cartItems = signal<CartItem[]>([cartItem]);
    const refreshedItem = { ...cartItem, price: 12 };
    const refreshResults = [[refreshedItem], [refreshedItem]];
    const cart = {
      items: cartItems,
      totalCount: computed(() => cartItems().reduce((total, item) => total + item.quantity, 0)),
      subtotal: computed(() =>
        cartItems().reduce((total, item) => total + item.price * item.quantity, 0),
      ),
      loading: signal(false),
      syncing: signal(false),
      updating: signal(false),
      previewCoupon: vi.fn(() =>
        of({
          code: 'SAVE10',
          type: 'PERCENTAGE' as const,
          subtotal: 24,
          discountAmount: 2.4,
          totalAmount: 21.6,
        }),
      ),
      removeItem: vi.fn(),
      updateQuantity: vi.fn(),
      refresh: vi.fn(() => {
        const items = refreshResults.shift() ?? cartItems();
        cartItems.set(items);
        return of(items);
      }),
      checkout: vi.fn(() =>
        of({
          id: 21,
          orderNumber: 'ORD-21',
          idempotencyKey: 'checkout-key',
          status: 'CONFIRMED',
          subtotalAmount: 24,
          discountAmount: 0,
          shippingAmount: 0,
          taxAmount: 0,
          taxRate: 0,
          couponCode: null,
          totalAmount: 24,
          createdAt: '2026-12-21T00:00:00Z',
          items: [],
          shippingAddress: null,
        } satisfies OrderResponse),
      ),
    };

    await TestBed.configureTestingModule({
      imports: [CheckoutComponent],
      providers: [
        provideRouter([]),
        { provide: CartService, useValue: cart },
        { provide: PaymentService, useValue: { payOrder: () => of({}) } },
        {
          provide: ShippingAddressService,
          useValue: {
            getAddresses: () =>
              of([
                {
                  id: 42,
                  label: 'Home',
                  recipientName: 'Taylor Customer',
                  phone: '555-0100',
                  addressLine1: '123 Main Street',
                  addressLine2: null,
                  city: 'Springfield',
                  region: 'CA',
                  postalCode: '90210',
                  country: 'US',
                  defaultAddress: true,
                },
              ]),
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(CheckoutComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;

    component.placeOrder();

    expect(cart.refresh).toHaveBeenCalledTimes(1);
    expect(cart.checkout).not.toHaveBeenCalled();
    expect(component.errorMessage()).toContain('Cart details changed');
    expect(cartItems()[0].price).toBe(12);

    component.couponCode.set('SAVE10');
    component.applyCoupon();
    expect(cart.previewCoupon).toHaveBeenCalledWith('SAVE10');
    expect(component.couponQuote()?.discountAmount).toBe(2.4);

    component.placeOrder();

    expect(cart.refresh).toHaveBeenCalledTimes(2);
    expect(cart.checkout).toHaveBeenCalledWith(42, expect.any(String), 'SAVE10');
    expect(component.confirmedOrder()?.orderNumber).toBe('ORD-21');
  });
});
