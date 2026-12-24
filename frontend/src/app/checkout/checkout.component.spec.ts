import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { CartItem, CheckoutQuote, OrderResponse } from '../models/order.model';
import { CheckoutComponent } from './checkout.component';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { ShippingAddressService } from '../services/shipping-address.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';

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
      quoteCheckout: vi.fn((_addressId: number, couponCode: string | null, option: string) => {
        const subtotal = cartItems().reduce((total, item) => total + item.price * item.quantity, 0);
        const discount = couponCode ? 2.4 : 0;
        return of<CheckoutQuote>({
          currency: 'EUR',
          subtotalAmount: subtotal,
          discountAmount: discount,
          shippingAmount: 0,
          taxAmount: 0,
          taxRate: 0,
          couponCode,
          totalAmount: subtotal - discount,
          shippingOptionCode: option,
          shippingOptions: [],
        });
      }),
      removeItem: vi.fn(),
      updateQuantity: vi.fn(),
      refresh: vi.fn(() => {
        const items = refreshResults.shift() ?? cartItems();
        cartItems.set(items);
        return of(items);
      }),
      checkout: vi.fn((_addressId: number, _key: string, _coupon: string | null, _option: string, _total: number, _currency: string, _giftTokens: string[]) =>
        of({
          id: 21,
          orderNumber: 'ORD-21',
          idempotencyKey: 'checkout-key',
          status: 'CONFIRMED',
          currency: 'EUR',
          subtotalAmount: 24,
          discountAmount: 0,
          shippingAmount: 0,
          shippingOptionCode: 'STANDARD',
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
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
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
    const giftCheckout = TestBed.inject(GiftRegistryCheckoutService);
    giftCheckout.queueClaim('reserved-gift-token', 7, 2);

    cart.quoteCheckout.mockReturnValueOnce(throwError(() => ({
      error: { message: 'Tax service unavailable.' },
    })));
    component.retryQuote();
    expect(component.checkoutQuote()).toBeNull();
    expect(component.quoteErrorMessage()).toBe('Tax service unavailable.');
    component.retryQuote();
    expect(component.checkoutQuote()).not.toBeNull();
    cart.quoteCheckout.mockReturnValueOnce(of({ ...component.checkoutQuote()!, currency: '' }));
    component.retryQuote();
    expect(component.checkoutQuote()).toBeNull();
    expect(component.quoteErrorMessage()).toContain('no valid currency');
    component.retryQuote();

    component.placeOrder();

    expect(cart.refresh).toHaveBeenCalledTimes(1);
    expect(cart.checkout).not.toHaveBeenCalled();
    expect(component.errorMessage()).toContain('Cart details changed');
    expect(cartItems()[0].price).toBe(12);
    fixture.detectChanges();

    component.couponCode.set('SAVE10');
    component.applyCoupon();
    expect(cart.previewCoupon).toHaveBeenCalledWith('SAVE10');
    expect(component.couponQuote()?.discountAmount).toBe(2.4);
    fixture.detectChanges();

    cart.checkout.mockReturnValueOnce(throwError(() => ({
      status: 409,
      error: { message: 'Checkout pricing changed.' },
    })));
    const quotesBeforeConflict = cart.quoteCheckout.mock.calls.length;
    component.placeOrder();

    expect(cart.refresh).toHaveBeenCalledTimes(2);
    expect(cart.checkout).toHaveBeenCalledWith(
      42,
      expect.any(String),
      'SAVE10',
      'STANDARD',
      21.6,
      'EUR',
      ['reserved-gift-token'],
    );
    expect(component.errorMessage()).toContain('Checkout pricing changed');
    expect(cart.quoteCheckout).toHaveBeenCalledTimes(quotesBeforeConflict + 1);
    const firstKey = cart.checkout.mock.calls[0][1];
    component.placeOrder();
    expect(cart.checkout.mock.calls[1][1]).toBe(firstKey);
    expect(component.confirmedOrder()?.orderNumber).toBe('ORD-21');
    expect(giftCheckout.tokensForCart(cartItems())).toEqual([]);
    sessionStorage.clear();
  });
});
