//Reuses generated keys across retries for both order creation and mock payment:
import { CurrencyPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { PaymentService } from '../services/payment.service';

@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [CurrencyPipe],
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
        <button type="button" [disabled]="submitting()" (click)="placeOrder()">
          {{ submitting() ? 'Submitting...' : 'Place Order' }}
        </button>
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
export class CheckoutComponent {
  readonly cart = inject(CartService);
  private readonly orderService = inject(OrderService);
  private readonly paymentService = inject(PaymentService);

  private orderPendingKey: string | null = null;
  private paymentPendingKey: string | null = null;
  readonly submitting = signal(false);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly confirmedOrder = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly paymentMethod = signal('MOCK_SUCCESS');

  onQtyChange(productId: number, event: Event): void {
    const qty = Number((event.target as HTMLInputElement).value);
    this.orderPendingKey = null;
    this.cart.updateQuantity(productId, qty);
  }

  placeOrder(): void {
    const items = this.cart.items().map(i => ({ productId: i.productId, quantity: i.quantity }));
    if (items.length === 0) return;

    this.orderPendingKey ??= crypto.randomUUID();
    this.submitting.set(true);
    this.errorMessage.set(null);

    this.orderService.createOrder({ items }, this.orderPendingKey).subscribe({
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