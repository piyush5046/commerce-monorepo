//Reuses a generated Idempotency-Key across retries of the same cart checkout until the order succeeds:
import { CurrencyPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { OrderResponse } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-checkout',
  standalone: true,
  imports: [CurrencyPipe],
  template: `
    <h2>Cart & Checkout</h2>

    @if (cart.items().length === 0) {
      <p>Your cart is empty.</p>
    } @else {
      <table border="1" cellpadding="8">
        <thead>
          <tr>
            <th>SKU</th>
            <th>Name</th>
            <th>Price</th>
            <th>Qty</th>
            <th>Line Total</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          @for (item of cart.items(); track item.productId) {
            <tr>
              <td>{{ item.sku }}</td>
              <td>{{ item.name }}</td>
              <td>{{ item.price | currency }}</td>
              <td>
                <input
                  type="number"
                  min="1"
                  [value]="item.quantity"
                  (change)="onQtyChange(item.productId, $event)"
                />
              </td>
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

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }

    @if (confirmedOrder(); as order) {
      <div style="margin-top:16px; padding:12px; border:1px solid #16a34a;">
        <h3>Order Confirmed: {{ order.orderNumber }}</h3>
        <p>Status: {{ order.status }} | Total: {{ order.totalAmount | currency }}</p>
      </div>
    }
  `,
})
export class CheckoutComponent {
  readonly cart = inject(CartService);
  private readonly orderService = inject(OrderService);

  private pendingKey: string | null = null;
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly confirmedOrder = signal<OrderResponse | null>(null);

  onQtyChange(productId: number, event: Event): void {
    const qty = Number((event.target as HTMLInputElement).value);
    this.pendingKey = null;
    this.cart.updateQuantity(productId, qty);
  }

  placeOrder(): void {
    const items = this.cart.items().map((i) => ({
      productId: i.productId,
      quantity: i.quantity,
    }));
    if (items.length === 0) return;

    this.pendingKey ??= crypto.randomUUID();
    this.submitting.set(true);
    this.errorMessage.set(null);

    this.orderService.createOrder({ items }, this.pendingKey).subscribe({
      next: (order) => {
        this.confirmedOrder.set(order);
        this.pendingKey = null;
        this.cart.clear();
        this.submitting.set(false);
      },
      error: (err) => {
        this.errorMessage.set(
          err.status === 409
            ? (err?.error?.message ?? 'Out of stock (409 Conflict).')
            : (err?.error?.message ?? 'Checkout failed.')
        );
        this.submitting.set(false);
      },
    });
  }
}