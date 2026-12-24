//Reuses generated keys across retries for both order creation and mock payment:
import { MoneyPipe } from '../services/money.pipe';
import { Component, effect, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription, switchMap, throwError } from 'rxjs';
import { CartItem, CheckoutQuote, CouponQuote, OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { ShippingAddress } from '../models/shipping-address.model';
import { ShippingAddressService } from '../services/shipping-address.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';

@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <h2>Cart & Checkout</h2>

    @if (cart.items().length === 0 && !confirmedOrder()) {
      <p>Your cart is empty.</p>
    } @else {
      @if (cart.items().length > 0) {
        <table border="1" cellpadding="8">
          <thead>
            <tr>
              <th>SKU</th>
              <th>Name</th>
              <th>Price</th>
              <th>Qty</th>
              <th>Available</th>
              <th>Line Total</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (item of cart.items(); track item.productId) {
              <tr>
                <td>{{ item.sku }}</td>
                <td>{{ item.name }} @if (item.size) { Size: {{ item.size }} } @if (item.color) { Color: {{ item.color }} }</td>
                <td>{{ item.price | money }}</td>
                <td>
                  <input
                    type="number"
                    min="1"
                    [disabled]="submitting()"
                    [value]="item.quantity"
                    (change)="onQtyChange(item.productId, $event)"
                  />
                </td>
                <td>{{ item.availableStock ?? '—' }}</td>
                <td>{{ item.price * item.quantity | money }}</td>
                <td>
                  <button type="button" [disabled]="submitting()" (click)="removeItem(item.productId)">Remove</button>
                </td>
              </tr>
            }
          </tbody>
        </table>
        <p><strong>Subtotal:</strong> {{ cart.subtotal() | money }}</p>
        <section>
          <label>
            Coupon code
            <input
              type="text"
              maxlength="32"
              autocomplete="off"
              [disabled]="submitting()"
              [value]="couponCode()"
              (input)="updateCouponCode($event)"
            />
          </label>
          @if (couponQuote(); as quote) {
            <button type="button" [disabled]="submitting()" (click)="removeCoupon()">Remove coupon</button>
            <p>Discount ({{ quote.code }}): −{{ quote.discountAmount | money }}</p>
            <p>Shipping and tax are calculated for the selected address at checkout.</p>
          } @else {
            <button
              type="button"
              [disabled]="submitting() || couponApplying() || !couponCode().trim() || cart.updating()"
              (click)="applyCoupon()"
            >
              {{ couponApplying() ? 'Applying...' : 'Apply coupon' }}
            </button>
          }
        </section>
        @if (loadingAddresses()) {
          <p>Loading saved addresses...</p>
        } @else if (addresses().length === 0) {
          <p>
            You need a shipping address before placing your order.
            <a routerLink="/addresses">Add an address</a>
          </p>
        } @else {
          <label>
            Ship to
            <select [disabled]="submitting()" [value]="selectedAddressId() ?? ''" (change)="selectAddress($event)">
              @for (address of addresses(); track address.id) {
                <option [value]="address.id">
                  {{ address.label }} — {{ address.addressLine1 }}, {{ address.city }}
                  {{ address.defaultAddress ? '(Default)' : '' }}
                </option>
              }
            </select>
          </label>
          @if (selectedAddress(); as address) {
            <p>
              {{ address.recipientName }} · {{ address.phone }}<br />
              {{ address.addressLine1 }}
              @if (address.addressLine2) {
                , {{ address.addressLine2 }}
              }
              <br />
              {{ address.city }}, {{ address.region }} {{ address.postalCode }},
              {{ address.country }}
            </p>
          }
          @if (quoteLoading()) {
            <p>Calculating shipping, tax, and total...</p>
          } @else if (checkoutQuote(); as quote) {
            <section aria-label="Checkout estimate">
              <h3>Order estimate</h3>
              <fieldset>
                <legend>Shipping option</legend>
                @for (option of quote.shippingOptions; track option.code) {
                  <label>
                    <input
                      type="radio"
                      name="shippingOption"
                      [disabled]="submitting()"
                      [value]="option.code"
                      [checked]="selectedShippingOptionCode() === option.code"
                      (change)="selectShippingOption(option.code)"
                    />
                    {{ option.label }} — {{ option.shippingAmount | money:quote.currency }}
                    (estimated total {{ option.totalAmount | money:quote.currency }})
                  </label>
                }
              </fieldset>
              <p>Subtotal: {{ quote.subtotalAmount | money:quote.currency }}</p>
              @if (quote.discountAmount > 0) {
                <p>Discount{{ quote.couponCode ? ' (' + quote.couponCode + ')' : '' }}: −{{ quote.discountAmount | money:quote.currency }}</p>
              }
              <p>Shipping: {{ quote.shippingAmount | money:quote.currency }}</p>
              <p>Tax: {{ quote.taxAmount | money:quote.currency }}</p>
              <p><strong>Estimated total: {{ quote.totalAmount | money:quote.currency }}</strong></p>
            </section>
          } @else if (quoteErrorMessage()) {
            <p style="color:#b91c1c;">{{ quoteErrorMessage() }}</p>
            <button type="button" (click)="retryQuote()">Retry estimate</button>
          }
          <button
            type="button"
            [disabled]="
              submitting() ||
              couponApplying() ||
              cart.loading() ||
              cart.syncing() ||
              cart.updating() ||
              quoteLoading() ||
              !checkoutQuote() ||
              !selectedAddressId()
            "
            (click)="placeOrder()"
          >
            {{ submitting() ? 'Submitting...' : 'Place Order' }}
          </button>
          <a routerLink="/addresses">Manage saved addresses</a>
        }
      }
    }

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }

    @if (paymentReturnState()) {
      <section>
        <h3>Payment status</h3>
        @if (payment(); as result) {
          @if (result.status === 'SUCCEEDED') {
            <p>Payment confirmed for order {{ result.orderId }}.</p>
          } @else if (paymentReturnState() === 'cancelled') {
            <p>Checkout was cancelled. Your order remains unpaid.</p>
          } @else if (result.status === 'FAILED') {
            <p>Payment failed for order {{ result.orderId }}.</p>
          } @else {
            <p>Waiting for Stripe to confirm payment for order {{ result.orderId }}.</p>
          }
          @if (result.status !== 'SUCCEEDED') {
            <button type="button" [disabled]="paying()" (click)="refreshPayment(result.orderId)">
              Check payment status
            </button>
            @if (paymentReturnState() === 'cancelled' || result.status === 'FAILED') {
              <button type="button" [disabled]="paying()" (click)="pay(result.orderId)">
                {{ paying() ? 'Redirecting...' : 'Try payment again' }}
              </button>
            }
          }
        } @else if (paying()) {
          <p>Checking payment status...</p>
        }
      </section>
    }

    @if (confirmedOrder(); as order) {
      <div style="margin-top:16px; padding:12px; border:1px solid #16a34a;">
        <h3>Order Created: {{ order.orderNumber }}</h3>
        <p>Subtotal: {{ order.subtotalAmount | money:order.currency }}</p>
        @if (order.couponCode) {
          <p>Discount ({{ order.couponCode }}): −{{ order.discountAmount | money:order.currency }}</p>
        }
        <p>Shipping: {{ order.shippingAmount | money:order.currency }}</p>
        <p>Tax: {{ order.taxAmount | money:order.currency }}</p>
        <p>Status: {{ order.status }}</p>
        <p><strong>Total: {{ order.totalAmount | money:order.currency }}</strong></p>
        <button
          type="button"
          [disabled]="paying() || payment()?.status === 'SUCCEEDED'"
          (click)="pay(order.id)"
        >
          {{ payment()?.status === 'SUCCEEDED' ? 'Paid' : paying() ? 'Processing...' : 'Pay now' }}
        </button>

        @if (payment(); as result) {
          <p>Payment status: {{ result.status }} ({{ result.providerReference }})</p>
        }
      </div>
    }
  `,
})
export class CheckoutComponent implements OnInit, OnDestroy {
  readonly cart = inject(CartService);
  private readonly paymentService = inject(PaymentService);
  private readonly addressService = inject(ShippingAddressService);
  private readonly route = inject(ActivatedRoute);
  private readonly giftRegistryCheckout = inject(GiftRegistryCheckoutService);

  private orderPendingKey: string | null = null;
  private orderPendingFingerprint: string | null = null;
  private paymentPendingKey: string | null = null;
  readonly submitting = signal(false);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly confirmedOrder = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly paymentReturnState = signal<'success' | 'cancelled' | null>(null);
  readonly addresses = signal<ShippingAddress[]>([]);
  readonly selectedAddressId = signal<number | null>(null);
  readonly loadingAddresses = signal(true);
  readonly couponCode = signal('');
  readonly couponQuote = signal<CouponQuote | null>(null);
  readonly couponApplying = signal(false);
  readonly checkoutQuote = signal<CheckoutQuote | null>(null);
  readonly quoteLoading = signal(false);
  readonly quoteErrorMessage = signal<string | null>(null);
  readonly selectedShippingOptionCode = signal<'STANDARD' | 'EXPRESS'>('STANDARD');
  private quoteFingerprint = '';
  private quoteSubscription: Subscription | null = null;

  constructor() {
    effect(() => this.requestCheckoutQuote());
  }

  ngOnInit(): void {
    this.route.queryParamMap.subscribe((params) => {
      const state = params.get('payment');
      const orderId = Number(params.get('order_id'));
      if ((state === 'success' || state === 'cancelled') && Number.isInteger(orderId) && orderId > 0) {
        this.paymentReturnState.set(state);
        this.refreshPayment(orderId);
      }
    });

    this.addressService.getAddresses().subscribe({
      next: (addresses) => {
        this.addresses.set(addresses);
        this.selectedAddressId.set(
          addresses.find((address) => address.defaultAddress)?.id ?? addresses[0]?.id ?? null,
        );
        this.loadingAddresses.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not load saved addresses.');
        this.loadingAddresses.set(false);
      },
    });
  }

  ngOnDestroy(): void {
    this.quoteSubscription?.unsubscribe();
  }

  private requestCheckoutQuote(force = false): void {
    const addressId = this.selectedAddressId();
    const items = this.cart.items();
    const couponCode = this.couponQuote()?.code ?? null;
    const shippingOptionCode = this.selectedShippingOptionCode();
    const cartBusy = this.cart.loading() || this.cart.syncing() || this.cart.updating();
    if (addressId === null || items.length === 0 || cartBusy) {
      this.quoteSubscription?.unsubscribe();
      this.quoteFingerprint = '';
      this.checkoutQuote.set(null);
      this.quoteLoading.set(false);
      return;
    }

    const fingerprint = JSON.stringify({
      addressId,
      couponCode,
      shippingOptionCode,
      items: [...items]
        .sort((left, right) => left.productId - right.productId)
        .map(({ productId, price, quantity }) => [productId, price, quantity]),
    });
    if (!force && fingerprint === this.quoteFingerprint) return;

    this.quoteFingerprint = fingerprint;
    this.quoteSubscription?.unsubscribe();
    this.checkoutQuote.set(null);
    this.quoteErrorMessage.set(null);
    this.quoteLoading.set(true);
    this.quoteSubscription = this.cart.quoteCheckout(addressId, couponCode, shippingOptionCode).subscribe({
      next: (quote) => {
        if (fingerprint !== this.quoteFingerprint) return;
        if (typeof quote.currency !== 'string' || !/^[A-Z]{3}$/.test(quote.currency)) {
          this.quoteErrorMessage.set('Checkout estimate has no valid currency. Please retry.');
          this.quoteLoading.set(false);
          return;
        }
        this.checkoutQuote.set(quote);
        this.quoteLoading.set(false);
      },
      error: (error) => {
        if (fingerprint !== this.quoteFingerprint) return;
        this.quoteErrorMessage.set(error.error?.message ?? 'Could not calculate checkout total.');
        this.quoteLoading.set(false);
      },
    });
  }

  selectedAddress(): ShippingAddress | null {
    return this.addresses().find((address) => address.id === this.selectedAddressId()) ?? null;
  }

  selectAddress(event: Event): void {
    const id = Number((event.target as HTMLSelectElement).value);
    this.selectedAddressId.set(Number.isInteger(id) && id > 0 ? id : null);
  }

  selectShippingOption(optionCode: string): void {
    if (optionCode === 'STANDARD' || optionCode === 'EXPRESS') {
      this.selectedShippingOptionCode.set(optionCode);
    }
  }

  retryQuote(): void {
    this.requestCheckoutQuote(true);
  }

  onQtyChange(productId: number, event: Event): void {
    const qty = Number((event.target as HTMLInputElement).value);
    this.orderPendingKey = null;
    this.couponQuote.set(null);
    this.cart.updateQuantity(productId, qty);
  }

  removeItem(productId: number): void {
    this.orderPendingKey = null;
    this.couponQuote.set(null);
    this.cart.removeItem(productId);
  }

  updateCouponCode(event: Event): void {
    const code = (event.target as HTMLInputElement).value;
    this.couponCode.set(code);
    this.couponQuote.set(null);
    this.orderPendingKey = null;
  }

  applyCoupon(): void {
    const code = this.couponCode().trim();
    if (!code) return;
    this.couponApplying.set(true);
    this.errorMessage.set(null);
    this.cart.previewCoupon(code).subscribe({
      next: (quote) => {
        this.couponCode.set(quote.code);
        this.couponQuote.set(quote);
        this.orderPendingKey = null;
        this.couponApplying.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not apply this coupon.');
        this.couponApplying.set(false);
      },
    });
  }

  removeCoupon(): void {
    this.couponCode.set('');
    this.couponQuote.set(null);
    this.orderPendingKey = null;
    this.errorMessage.set(null);
  }

  placeOrder(): void {
    const shippingAddressId = this.selectedAddressId();
    const quote = this.checkoutQuote();
    if (shippingAddressId === null || quote === null) return;

    const currentCartSnapshot = this.cartSnapshot(this.cart.items());
    const fingerprint = JSON.stringify([
      shippingAddressId,
      quote.couponCode,
      quote.shippingOptionCode,
      quote.totalAmount,
      quote.currency,
      currentCartSnapshot,
    ]);
    if (fingerprint !== this.orderPendingFingerprint) {
      this.orderPendingKey = null;
      this.orderPendingFingerprint = fingerprint;
    }
    const idempotencyKey = (this.orderPendingKey ??= crypto.randomUUID());
    this.submitting.set(true);
    this.errorMessage.set(null);
    let giftReservationTokens: string[] = [];

    this.cart
      .refresh()
      .pipe(
        switchMap((items) => {
          const outOfStock = items.find(
            (item) => item.availableStock !== undefined && item.quantity > item.availableStock,
          );
          if (outOfStock) {
            return throwError(
              () =>
                new Error(
                  `${outOfStock.name} has only ${outOfStock.availableStock} available. Update its quantity before checkout.`,
                ),
            );
          }
          if (this.cartSnapshot(items) !== currentCartSnapshot) {
            return throwError(
              () =>
                new Error(
                  'Cart details changed. Review updated prices, quantities, and stock, then place the order again.',
                ),
            );
          }
          giftReservationTokens = this.giftRegistryCheckout.tokensForCart(items);
          return this.cart.checkout(
            shippingAddressId,
            idempotencyKey,
            quote.couponCode,
            quote.shippingOptionCode,
            quote.totalAmount,
            quote.currency,
            giftReservationTokens,
          );
        }),
      )
      .subscribe({
        next: (order) => {
          this.giftRegistryCheckout.clearClaims(giftReservationTokens);
          this.confirmedOrder.set(order);
          this.orderPendingKey = null;
          this.paymentPendingKey = null;
          this.payment.set(null);
          this.submitting.set(false);
        },
        error: (err) => {
          this.errorMessage.set(err.error?.message ?? err.message ?? 'Checkout failed.');
          if (err.status === 409) {
            this.requestCheckoutQuote(true);
          }
          this.submitting.set(false);
        },
      });
  }

  private cartSnapshot(items: CartItem[]): string {
    return JSON.stringify(
      [...items]
        .sort((left, right) => left.productId - right.productId)
        .map((item) => [
          item.productId,
          item.sku,
          item.name,
          item.price,
          item.quantity,
          item.availableStock ?? null,
        ]),
    );
  }

  pay(orderId: number): void {
    this.paymentPendingKey ??= crypto.randomUUID();
    this.paying.set(true);
    this.errorMessage.set(null);

    this.paymentService
      .payOrder(orderId, { paymentMethod: 'STRIPE' }, this.paymentPendingKey)
      .subscribe({
        next: (payment) => {
          this.payment.set(payment);
          this.paying.set(false);
          if (payment.checkoutUrl) {
            window.location.assign(payment.checkoutUrl);
            return;
          }
          if (payment.status === 'SUCCEEDED') {
            this.paymentPendingKey = null;
          } else if (payment.status === 'FAILED') {
            this.paymentPendingKey = null;
            this.errorMessage.set('Payment declined. Please try again.');
          }
        },
        error: (err) => {
          this.errorMessage.set(err.error?.message ?? 'Payment failed.');
          this.paying.set(false);
        },
      });
  }

  refreshPayment(orderId: number): void {
    this.paying.set(true);
    this.paymentService.getPayment(orderId).subscribe({
      next: (payment) => {
        this.payment.set(payment);
        this.paying.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not load payment status.');
        this.paying.set(false);
      },
    });
  }
}
