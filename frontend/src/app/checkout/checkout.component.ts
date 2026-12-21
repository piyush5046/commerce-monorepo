//Reuses generated keys across retries for both order creation and mock payment:
import { CurrencyPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { PaymentService } from '../services/payment.service';
import { ShippingAddress } from '../models/shipping-address.model';
import { ShippingAddressService } from '../services/shipping-address.service';

@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [CurrencyPipe, RouterLink],
  template: `
    <h2>Cart & Checkout</h2>

    @if (cart.items().length === 0 && !confirmedOrder()) {
      <p>Your cart is empty.</p>
    } @else {
      @if (cart.items().length > 0) {
        <table border="1" cellpadding="8">
          <thead>
            <tr><th>SKU</th><th>Name</th><th>Price</th><th>Qty</th><th>Line Total</th><th></th></tr>
          </thead>
          <tbody>
            @for (item of cart.items(); track item.productId) {
              <tr>
                <td>{{ item.sku }}</td>
                <td>{{ item.name }}</td>
                <td>{{ item.price | currency }}</td>
                <td><input type="number" min="1" [value]="item.quantity" (change)="onQtyChange(item.productId, $event)" /></td>
                <td>{{ item.price * item.quantity | currency }}</td>
                <td><button type="button" (click)="cart.removeItem(item.productId)">Remove</button></td>
              </tr>
            }
          </tbody>
        </table>
        <p><strong>Subtotal:</strong> {{ cart.subtotal() | currency }}</p>
        @if (loadingAddresses()) {
          <p>Loading saved addresses...</p>
        } @else if (addresses().length === 0) {
          <p>You need a shipping address before placing your order. <a routerLink="/addresses">Add an address</a></p>
        } @else {
          <label>
            Ship to
            <select [value]="selectedAddressId() ?? ''" (change)="selectAddress($event)">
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
              {{ address.addressLine1 }}@if (address.addressLine2) {, {{ address.addressLine2 }}}<br />
              {{ address.city }}, {{ address.region }} {{ address.postalCode }}, {{ address.country }}
            </p>
          }
          <button type="button" [disabled]="submitting() || !selectedAddressId()" (click)="placeOrder()">
            {{ submitting() ? 'Submitting...' : 'Place Order' }}
          </button>
          <a routerLink="/addresses">Manage saved addresses</a>
        }
      }
    }

    @if (errorMessage()) { <p style="color:#b91c1c;">{{ errorMessage() }}</p> }

    @if (confirmedOrder(); as order) {
      <div style="margin-top:16px; padding:12px; border:1px solid #16a34a;">
        <h3>Order Created: {{ order.orderNumber }}</h3>
        <p>Status: {{ order.status }} | Total: {{ order.totalAmount | currency }}</p>
        <label>Payment method:
          <select [value]="paymentMethod()" (change)="paymentMethod.set($any($event.target).value)">
            <option value="MOCK_SUCCESS">Mock success</option>
            <option value="MOCK_FAILURE">Mock failure</option>
          </select>
        </label>
        <button type="button" [disabled]="paying() || payment()?.status === 'SUCCEEDED'" (click)="pay(order.id)">
          {{ payment()?.status === 'SUCCEEDED' ? 'Paid' : (paying() ? 'Processing...' : 'Pay now') }}
        </button>

        @if (payment(); as result) {
          <p>Payment status: {{ result.status }} ({{ result.providerReference }})</p>
        }
      </div>
    }
  `,
})
export class CheckoutComponent implements OnInit {
  readonly cart = inject(CartService);
  private readonly orderService = inject(OrderService);
  private readonly paymentService = inject(PaymentService);
  private readonly addressService = inject(ShippingAddressService);

  private orderPendingKey: string | null = null;
  private paymentPendingKey: string | null = null;
  readonly submitting = signal(false);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly confirmedOrder = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly paymentMethod = signal('MOCK_SUCCESS');
  readonly addresses = signal<ShippingAddress[]>([]);
  readonly selectedAddressId = signal<number | null>(null);
  readonly loadingAddresses = signal(true);

  ngOnInit(): void {
    this.addressService.getAddresses().subscribe({
      next: addresses => {
        this.addresses.set(addresses);
        this.selectedAddressId.set(
          addresses.find(address => address.defaultAddress)?.id ?? addresses[0]?.id ?? null
        );
        this.loadingAddresses.set(false);
      },
      error: error => {
        this.errorMessage.set(error.error?.message ?? 'Could not load saved addresses.');
        this.loadingAddresses.set(false);
      },
    });
  }

  selectedAddress(): ShippingAddress | null {
    return this.addresses().find(address => address.id === this.selectedAddressId()) ?? null;
  }

  selectAddress(event: Event): void {
    const id = Number((event.target as HTMLSelectElement).value);
    this.selectedAddressId.set(Number.isInteger(id) && id > 0 ? id : null);
  }

  onQtyChange(productId: number, event: Event): void {
    const qty = Number((event.target as HTMLInputElement).value);
    this.orderPendingKey = null;
    this.cart.updateQuantity(productId, qty);
  }

  placeOrder(): void {
    const items = this.cart.items().map(i => ({ productId: i.productId, quantity: i.quantity }));
    const shippingAddressId = this.selectedAddressId();
    if (items.length === 0 || shippingAddressId === null) return;

    this.orderPendingKey ??= crypto.randomUUID();
    this.submitting.set(true);
    this.errorMessage.set(null);

    this.orderService.createOrder({ items, shippingAddressId }, this.orderPendingKey).subscribe({
      next: order => {
        this.confirmedOrder.set(order);
        this.orderPendingKey = null;
        this.paymentPendingKey = null;
        this.payment.set(null);
        this.cart.clear();
        this.submitting.set(false);
      },
      error: err => {
        this.errorMessage.set(err.status === 409 ? (err.error?.message ?? 'Out of stock.') : (err.error?.message ?? 'Checkout failed.'));
        this.submitting.set(false);
      },
    });
  }

  pay(orderId: number): void {
    this.paymentPendingKey ??= crypto.randomUUID();
    this.paying.set(true);
    this.errorMessage.set(null);

    this.paymentService.payOrder(orderId, { paymentMethod: this.paymentMethod() }, this.paymentPendingKey).subscribe({
      next: payment => {
        this.payment.set(payment);
        this.paying.set(false);
        if (payment.status === 'SUCCEEDED') {
          this.paymentPendingKey = null;
        } else if (payment.status === 'FAILED') {
          this.paymentPendingKey = null;
          this.errorMessage.set('Payment declined. Please try again.');
        }
      },
      error: err => {
        this.errorMessage.set(err.error?.message ?? 'Payment failed.');
        this.paying.set(false);
      },
    });
  }
}