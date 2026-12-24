import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { CartApiResponse } from '../models/cart.model';
import { CartService } from './cart.service';

const AUTH_KEY = 'commerce_auth_v1';
const CART_KEY = 'commerce_cart_v1';

describe('CartService', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    http.verify();
    localStorage.clear();
  });

  it('sends reviewed prices and refreshes the cart after buying again', () => {
    localStorage.setItem(AUTH_KEY, JSON.stringify({
      token: 'test-token', email: 'cart@example.com', role: 'CUSTOMER',
    }));
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(apiCart([]));
    const preview = { originalCurrency: 'USD', cartVersion: 3, items: [
      { orderItemId: 7, productId: 2, name: 'Chair', sku: 'CHAIR', size: null, color: null,
        quantity: 2, originalPrice: 10, currentPrice: 12, availableStock: 5, inCart: 0, available: true },
    ] };
    cart.buyAgain(4, preview, [7]).subscribe();
    const request = http.expectOne(`${environment.apiBaseUrl}/cart/buy-again/4`);
    expect(request.request.body).toEqual({ cartVersion: 3, items: [{ orderItemId: 7, currentPrice: 12 }] });
    request.flush(apiCart([{ productId: 2, sku: 'CHAIR', productName: 'Chair', unitPrice: 12,
      availableStock: 5, quantity: 2, lineTotal: 24 }]));
    expect(cart.items()[0].quantity).toBe(2);
    expect(cart.updating()).toBe(false);
  });

  it('keeps guest cart changes in local storage', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);

    cart.addProduct({
      id: 8,
      sku: 'GUEST-8',
      name: 'Guest Item',
      price: 18,
      stockQuantity: 4,
      averageRating: 0,
      reviewCount: 0,
      description: null,
      imageUrl: null,
      category: null,
    });

    expect(cart.items()).toEqual([
      {
        productId: 8,
        sku: 'GUEST-8',
        name: 'Guest Item',
        price: 18,
        quantity: 1,
        availableStock: 4,
      },
    ]);
    expect(JSON.parse(localStorage.getItem(CART_KEY) ?? '[]')).toHaveLength(1);
    http.expectNone(`${environment.apiBaseUrl}/cart`);
  });

  it('adds the requested gift-claim quantity to the guest cart', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    const product = {
      id: 8,
      sku: 'GUEST-8',
      name: 'Guest Item',
      price: 18,
      stockQuantity: 4,
    };

    cart.addProduct(product, 2);
    cart.addProduct(product, 1);

    expect(cart.items()[0].quantity).toBe(3);
    expect(JSON.parse(localStorage.getItem(CART_KEY) ?? '[]')[0].quantity).toBe(3);
    http.expectNone(`${environment.apiBaseUrl}/cart`);
  });

  it('merges guest quantities with the remote cart and respects current stock', () => {
    localStorage.setItem(
      AUTH_KEY,
      JSON.stringify({
        token: 'test-token',
        email: 'cart@example.com',
        role: 'CUSTOMER',
      }),
    );
    localStorage.setItem(
      CART_KEY,
      JSON.stringify([
        { productId: 1, sku: 'ONE', name: 'Old name', price: 10, quantity: 1 },
        { productId: 2, sku: 'TWO', name: 'New item', price: 20, quantity: 6 },
      ]),
    );
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    TestBed.flushEffects();

    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Server name',
          unitPrice: 12,
          availableStock: 8,
          quantity: 2,
          lineTotal: 24,
        },
      ]),
    );
    http.expectOne(`${environment.apiBaseUrl}/products/2`).flush({
      id: 2,
      sku: 'TWO',
      name: 'New item',
      price: 18,
      stockQuantity: 5,
    });
    http
      .expectOne(
        (request) =>
          request.method === 'PUT' &&
          request.url === `${environment.apiBaseUrl}/cart/items/1` &&
          request.body.quantity === 3,
      )
      .flush(
        apiCart([
          {
            productId: 1,
            sku: 'ONE',
            productName: 'Server name',
            unitPrice: 12,
            availableStock: 8,
            quantity: 3,
            lineTotal: 36,
          },
        ]),
      );
    http
      .expectOne(
        (request) =>
          request.method === 'POST' &&
          request.url === `${environment.apiBaseUrl}/cart/items/2` &&
          request.body.quantity === 5,
      )
      .flush(
        apiCart([
          {
            productId: 1,
            sku: 'ONE',
            productName: 'Server name',
            unitPrice: 12,
            availableStock: 8,
            quantity: 3,
            lineTotal: 36,
          },
          {
            productId: 2,
            sku: 'TWO',
            productName: 'New item',
            unitPrice: 18,
            availableStock: 5,
            quantity: 5,
            lineTotal: 90,
          },
        ]),
      );
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Server name',
          unitPrice: 12,
          availableStock: 8,
          quantity: 3,
          lineTotal: 36,
        },
        {
          productId: 2,
          sku: 'TWO',
          productName: 'New item',
          unitPrice: 18,
          availableStock: 5,
          quantity: 5,
          lineTotal: 90,
        },
      ]),
    );

    expect(cart.items().map((item) => [item.productId, item.quantity])).toEqual([
      [1, 3],
      [2, 5],
    ]);
    expect(cart.items()[0].price).toBe(12);
    expect(localStorage.getItem(CART_KEY)).toBeNull();
    expect(cart.syncing()).toBe(false);
    expect(cart.syncNotice()).toContain('reduced to match current stock');
    expect(cart.syncNotice()).toContain('guest-cart prices changed');
  });

  it('merges a guest option without combining it with the default product', () => {
    localStorage.setItem(AUTH_KEY, JSON.stringify({
      token: 'test-token', email: 'cart@example.com', role: 'CUSTOMER',
    }));
    localStorage.setItem(CART_KEY, JSON.stringify([
      { productId: 2, sku: 'BLUE', name: 'Shirt', price: 20, quantity: 1, size: 'M', color: 'Blue' },
    ]));
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    TestBed.flushEffects();
    const defaultItem = {
      productId: 1, sku: 'DEFAULT', productName: 'Shirt', unitPrice: 10,
      availableStock: 5, quantity: 1, lineTotal: 10,
    };
    const variantItem = {
      productId: 2, sku: 'BLUE', productName: 'Shirt', unitPrice: 20,
      availableStock: 2, quantity: 1, lineTotal: 20, variantSize: 'M', variantColor: 'Blue',
    };
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(apiCart([defaultItem]));
    http.expectOne(`${environment.apiBaseUrl}/products/2`).flush({
      id: 2,
      price: 20,
      stockQuantity: 2,
    });
    const add = http.expectOne(`${environment.apiBaseUrl}/cart/items/2`);
    expect(add.request.body).toEqual({ quantity: 1 });
    add.flush(apiCart([defaultItem, variantItem]));
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(apiCart([defaultItem, variantItem]));
    expect(cart.items().map((item) => [item.productId, item.size, item.color])).toEqual([
      [1, undefined, undefined], [2, 'M', 'Blue'],
    ]);
    expect(cart.syncNotice()).toBeNull();
  });

  it('retries a partially completed guest merge without adding completed items twice', () => {
    localStorage.setItem(
      AUTH_KEY,
      JSON.stringify({
        token: 'test-token',
        email: 'cart@example.com',
        role: 'CUSTOMER',
      }),
    );
    localStorage.setItem(
      CART_KEY,
      JSON.stringify([
        { productId: 1, sku: 'ONE', name: 'Item one', price: 10, quantity: 1 },
        { productId: 2, sku: 'TWO', name: 'Item two', price: 20, quantity: 1 },
      ]),
    );
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    TestBed.flushEffects();

    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Item one',
          unitPrice: 10,
          availableStock: 8,
          quantity: 2,
          lineTotal: 20,
        },
      ]),
    );
    http.expectOne(`${environment.apiBaseUrl}/products/2`).flush({
      id: 2,
      sku: 'TWO',
      name: 'Item two',
      price: 20,
      stockQuantity: 5,
    });
    http.expectOne(`${environment.apiBaseUrl}/cart/items/1`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Item one',
          unitPrice: 10,
          availableStock: 8,
          quantity: 3,
          lineTotal: 30,
        },
      ]),
    );
    http
      .expectOne(`${environment.apiBaseUrl}/cart/items/2`)
      .flush({ message: 'Temporary cart error' }, { status: 503, statusText: 'Unavailable' });

    expect(cart.syncFailed()).toBe(true);
    expect(localStorage.getItem(CART_KEY)).not.toBeNull();
    expect(localStorage.getItem('commerce_cart_merge_v1_cart@example.com')).not.toBeNull();

    cart.retrySync();
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Item one',
          unitPrice: 10,
          availableStock: 8,
          quantity: 3,
          lineTotal: 30,
        },
      ]),
    );
    http.expectOne(`${environment.apiBaseUrl}/products/2`).flush({
      id: 2,
      sku: 'TWO',
      name: 'Item two',
      price: 20,
      stockQuantity: 5,
    });
    http.expectOne(`${environment.apiBaseUrl}/cart/items/2`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Item one',
          unitPrice: 10,
          availableStock: 8,
          quantity: 3,
          lineTotal: 30,
        },
        {
          productId: 2,
          sku: 'TWO',
          productName: 'Item two',
          unitPrice: 20,
          availableStock: 5,
          quantity: 1,
          lineTotal: 20,
        },
      ]),
    );
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 1,
          sku: 'ONE',
          productName: 'Item one',
          unitPrice: 10,
          availableStock: 8,
          quantity: 3,
          lineTotal: 30,
        },
        {
          productId: 2,
          sku: 'TWO',
          productName: 'Item two',
          unitPrice: 20,
          availableStock: 5,
          quantity: 1,
          lineTotal: 20,
        },
      ]),
    );

    expect(cart.syncFailed()).toBe(false);
    expect(cart.items().map((item) => [item.productId, item.quantity])).toEqual([
      [1, 3],
      [2, 1],
    ]);
    expect(localStorage.getItem(CART_KEY)).toBeNull();
  });

  it('refreshes prices and submits checkout through the address-aware cart endpoint', () => {
    localStorage.setItem(
      AUTH_KEY,
      JSON.stringify({
        token: 'test-token',
        email: 'cart@example.com',
        role: 'CUSTOMER',
      }),
    );
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const cart = TestBed.inject(CartService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(apiCart([]));

    let orderNumber = '';
    cart.refresh().subscribe();
    http.expectOne(`${environment.apiBaseUrl}/cart`).flush(
      apiCart([
        {
          productId: 3,
          sku: 'REFRESH',
          productName: 'Refreshed item',
          unitPrice: 29,
          availableStock: 6,
          quantity: 2,
          lineTotal: 58,
        },
      ]),
    );
    expect(cart.items()[0].price).toBe(29);
    expect(cart.items()[0].availableStock).toBe(6);

    cart.quoteCheckout(42, 'SAVE10', 'EXPRESS').subscribe();
    const quote = http.expectOne(`${environment.apiBaseUrl}/cart/checkout/quote`);
    expect(quote.request.body).toEqual({
      shippingAddressId: 42, couponCode: 'SAVE10', shippingOptionCode: 'EXPRESS',
    });
    quote.flush({});

    cart.checkout(42, 'checkout-key', 'SAVE10', 'EXPRESS', 60).subscribe((order) => (orderNumber = order.orderNumber));
    const checkout = http.expectOne(`${environment.apiBaseUrl}/cart/checkout`);
    expect(checkout.request.method).toBe('POST');
    expect(checkout.request.body).toEqual({
      shippingAddressId: 42, couponCode: 'SAVE10', shippingOptionCode: 'EXPRESS', quotedTotalAmount: 60,
    });
    expect(checkout.request.headers.get('Idempotency-Key')).toBe('checkout-key');
    checkout.flush({
      id: 20,
      orderNumber: 'ORD-20',
      idempotencyKey: 'checkout-key',
      status: 'CONFIRMED',
      subtotalAmount: 58,
      discountAmount: 0,
      couponCode: null,
      totalAmount: 58,
      createdAt: '2026-12-21T00:00:00Z',
      items: [],
      shippingAddress: null,
    });
    expect(orderNumber).toBe('ORD-20');
    expect(cart.items()).toEqual([]);
  });
});

function apiCart(items: CartApiResponse['items']): CartApiResponse {
  return {
    items,
    totalItems: items.reduce((total, item) => total + item.quantity, 0),
    subtotal: items.reduce((total, item) => total + item.lineTotal, 0),
  };
}
