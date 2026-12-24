import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { CartItem, CheckoutQuote, GuestCheckoutRequest, OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';

@Component({
  selector: 'app-guest-checkout',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <h2>Guest checkout</h2>
    @if (cart.items().length === 0 && !order()) {
      <p>Your cart is empty. <a routerLink="/">Continue shopping</a></p>
    } @else if (order(); as currentOrder) {
      <section>
        <h3>Order created: {{ currentOrder.orderNumber }}</h3>
        <p>A secure tracking link was sent to your email address.</p>
        <p>Order status: {{ currentOrder.status }}</p>
        <p>Total: {{ currentOrder.totalAmount | money:currentOrder.currency }}</p>
        @if (payment()?.status !== 'SUCCEEDED' && currentOrder.status !== 'CANCELLED') {
          <button type="button" [disabled]="paying()" (click)="pay()">
            {{ paying() ? 'Redirecting...' : 'Pay now' }}
          </button>
        }
        @if (payment()) {
          <p>Payment status: {{ payment()?.status }}</p>
          <button type="button" [disabled]="paying()" (click)="refreshPayment()">Refresh payment status</button>
        }
        <p><a routerLink="/register">Create an account</a> to save your details for next time.</p>
      </section>
    } @else {
      @if (cart.items().length) {
        <h3>Items</h3>
        <ul>
          @for (item of cart.items(); track item.productId) {
            <li>
              {{ item.name }} × {{ item.quantity }} — {{ item.price * item.quantity | money }}
              <button type="button" (click)="removeItem(item.productId)">Remove</button>
            </li>
          }
        </ul>
        <p>Subtotal: {{ cart.subtotal() | money }}</p>
      }

      <h3>Contact and delivery</h3>
      <label>Email <input type="email" required autocomplete="email" [value]="email()" (input)="setEmail($event)" /></label>
      <label>Recipient name <input required autocomplete="name" [value]="address().recipientName" (input)="setAddress('recipientName', $event)" /></label>
      <label>Phone <input required autocomplete="tel" [value]="address().phone" (input)="setAddress('phone', $event)" /></label>
      <label>Address <input required autocomplete="address-line1" [value]="address().addressLine1" (input)="setAddress('addressLine1', $event)" /></label>
      <label>Address line 2 <input autocomplete="address-line2" [value]="address().addressLine2" (input)="setAddress('addressLine2', $event)" /></label>
      <label>City <input required autocomplete="address-level2" [value]="address().city" (input)="setAddress('city', $event)" /></label>
      <label>Region <input required autocomplete="address-level1" [value]="address().region" (input)="setAddress('region', $event)" /></label>
      <label>Postal code <input required autocomplete="postal-code" [value]="address().postalCode" (input)="setAddress('postalCode', $event)" /></label>
      <label>Country code <input required maxlength="2" autocomplete="country" [value]="address().country" (input)="setAddress('country', $event)" /></label>
      <label>Coupon code <input maxlength="32" [value]="couponCode()" (input)="setCoupon($event)" /></label>
      <fieldset>
        <legend>Shipping option</legend>
        <label><input type="radio" name="guestShipping" value="STANDARD" [checked]="shippingOption() === 'STANDARD'" (change)="selectShippingOption('STANDARD')" /> Standard</label>
        <label><input type="radio" name="guestShipping" value="EXPRESS" [checked]="shippingOption() === 'EXPRESS'" (change)="selectShippingOption('EXPRESS')" /> Express</label>
      </fieldset>
      <button type="button" [disabled]="busy() || !readyToQuote()" (click)="quote()">Calculate total</button>
      @if (quoteResult(); as estimate) {
        <section>
          <p>Subtotal: {{ estimate.subtotalAmount | money:estimate.currency }}</p>
          <p>Shipping: {{ estimate.shippingAmount | money:estimate.currency }}</p>
          <p>Tax: {{ estimate.taxAmount | money:estimate.currency }}</p>
          <p><strong>Total: {{ estimate.totalAmount | money:estimate.currency }}</strong></p>
          <button type="button" [disabled]="busy()" (click)="placeOrder()">Place order</button>
        </section>
      }
    }
    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }
    <p><a routerLink="/">Continue shopping</a></p>
  `,
})
export class GuestCheckoutComponent implements OnInit {
  readonly cart = inject(CartService);
  private readonly payments = inject(PaymentService);
  private readonly route = inject(ActivatedRoute);
  private readonly giftRegistryCheckout = inject(GiftRegistryCheckoutService);
  readonly email = signal('');
  readonly address = signal({
    recipientName: '',
    phone: '',
    addressLine1: '',
    addressLine2: '',
    city: '',
    region: '',
    postalCode: '',
    country: '',
  });
  readonly couponCode = signal('');
  readonly shippingOption = signal<'STANDARD' | 'EXPRESS'>('STANDARD');
  readonly quoteResult = signal<CheckoutQuote | null>(null);
  readonly order = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly busy = signal(false);
  readonly paying = signal(false);
  private accessToken = '';
  private orderKey = '';
  private paymentKey = crypto.randomUUID();

  ngOnInit(): void {
    this.route.queryParamMap.subscribe((params) => {
      const state = params.get('payment');
      const orderId = Number(params.get('order_id'));
      if (state !== 'success' && state !== 'cancelled') return;
      const savedToken = Number.isInteger(orderId) ? sessionStorage.getItem(`guest-order-${orderId}`) : null;
      if (!savedToken) return;
      this.accessToken = savedToken;
      this.cart.getGuestOrder(savedToken).subscribe({
        next: (result) => {
          this.order.set(result.order);
          this.email.set('your email');
          this.refreshPayment();
        },
        error: () => this.errorMessage.set('Could not reload your guest order. Use the tracking link from your email.'),
      });
    });
  }

  setEmail(event: Event): void {
    this.email.set(this.inputValue(event));
    this.quoteResult.set(null);
    this.orderKey = '';
  }

  setAddress(field: keyof ReturnType<typeof this.address>, event: Event): void {
    const input = this.inputValue(event);
    this.address.update((value) => ({
      ...value,
      [field]: field === 'country' ? input.trim().toUpperCase() : input,
    }));
    this.quoteResult.set(null);
    this.orderKey = '';
  }

  inputValue(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  readyToQuote(): boolean {
    const address = this.address();
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.email())
      && [
        address.recipientName,
        address.phone,
        address.addressLine1,
        address.city,
        address.region,
        address.postalCode,
        address.country,
      ].every((value) => value.trim().length > 0)
      && address.country.length <= 2
      && this.cart.items().length > 0;
  }

  setCoupon(event: Event): void {
    this.couponCode.set(this.inputValue(event));
    this.quoteResult.set(null);
    this.orderKey = '';
  }

  selectShippingOption(option: 'STANDARD' | 'EXPRESS'): void {
    this.shippingOption.set(option);
    this.quoteResult.set(null);
    this.orderKey = '';
  }

  private request(giftReservationTokens: string[] = []): GuestCheckoutRequest {
    const address = this.address();
    const items: CartItem[] = this.cart.items();
    return {
      email: this.email().trim(),
      shippingAddress: { label: 'Delivery', ...address, defaultAddress: false },
      items: items.map(({ productId, quantity }) => ({ productId, quantity })),
      couponCode: this.couponCode().trim() || null,
      shippingOptionCode: this.shippingOption(),
      ...(giftReservationTokens.length ? { giftReservationTokens } : {}),
    };
  }

  quote(): void {
    if (!this.readyToQuote()) return;
    this.busy.set(true);
    this.errorMessage.set(null);
    this.cart.quoteGuestCheckout(this.request()).subscribe({
      next: (quote) => {
        this.quoteResult.set(quote);
        this.busy.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not calculate checkout total.');
        this.busy.set(false);
      },
    });
  }

  removeItem(productId: number): void {
    this.cart.removeItem(productId);
    this.quoteResult.set(null);
    this.orderKey = '';
  }

  placeOrder(): void {
    const quote = this.quoteResult();
    if (!quote || !this.readyToQuote()) return;
    this.orderKey ||= crypto.randomUUID();
    this.busy.set(true);
    this.errorMessage.set(null);
    const giftReservationTokens = this.giftRegistryCheckout.tokensForCart(this.cart.items());
    this.cart.guestCheckout({
      ...this.request(giftReservationTokens),
      quotedTotalAmount: quote.totalAmount,
      quotedCurrency: quote.currency,
    }, this.orderKey).subscribe({
      next: (response) => {
        this.giftRegistryCheckout.clearClaims(giftReservationTokens);
        this.accessToken = response.accessToken;
        this.order.set(response.order);
        sessionStorage.setItem(`guest-order-${response.order.id}`, response.accessToken);
        this.orderKey = '';
        this.cart.clear();
        this.busy.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Checkout failed.');
        this.busy.set(false);
      },
    });
  }

  pay(): void {
    const currentOrder = this.order();
    if (!currentOrder || !this.accessToken) return;
    this.paymentKey ||= crypto.randomUUID();
    this.paying.set(true);
    this.payments.payOrder(currentOrder.id, { paymentMethod: 'STRIPE' }, this.paymentKey, this.accessToken).subscribe({
      next: (payment) => {
        this.payment.set(payment);
        this.paying.set(false);
        if (payment.checkoutUrl) window.location.assign(payment.checkoutUrl);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not start payment.');
        this.paying.set(false);
      },
    });
  }

  refreshPayment(): void {
    const currentOrder = this.order();
    if (!currentOrder || !this.accessToken) return;
    this.paying.set(true);
    this.payments.getPayment(currentOrder.id, this.accessToken).subscribe({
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
