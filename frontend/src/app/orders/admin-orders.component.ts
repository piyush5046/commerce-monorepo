import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { OrderResponse } from '../models/order.model';
import { OrderService, OrderStatus } from '../services/order.service';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-admin-orders',
  standalone: true,
  imports: [CurrencyPipe, DatePipe, RouterLink],
  template: `
    <h2>Admin Order Management</h2>

    @if (error()) {
      <p style="color: red">{{ error() }}</p>
    }

    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>Order #</th>
          <th>Status</th>
          <th>Payment</th>
          <th>Shipment</th>
          <th>Total</th>
          <th>Created</th>
          <th>Items</th>
          <th>Update status</th>
          <th>Returns</th>
        </tr>
      </thead>
      <tbody>
        @for (order of orders(); track order.id) {
          <tr>
            <td>{{ order.orderNumber }}<br /><a [routerLink]="['/orders', order.id, 'receipt']">Receipt</a></td>
            <td>{{ order.status }}</td>
            <td>{{ order.paymentStatus ?? 'NOT PAID' }}</td>
            <td>
              @if (order.carrier && order.trackingNumber) {
                {{ order.carrier }}<br />
                Tracking: {{ order.trackingNumber }}
                @if (order.shippedAt) {
                  <br />Shipped {{ order.shippedAt | date:'short' }}
                }
                @if (order.deliveredAt) {
                  <br />Delivered {{ order.deliveredAt | date:'short' }}
                }
              } @else {
                Not shipped
              }
            </td>
            <td>
              Subtotal: {{ order.subtotalAmount | currency }}<br />
              @if (order.couponCode) {
                {{ order.couponCode }}: −{{ order.discountAmount | currency }}<br />
              }
              Shipping: {{ order.shippingAmount | currency }}<br />
              Tax: {{ order.taxAmount | currency }}<br />
              Total: {{ order.totalAmount | currency }}
            </td>
            <td>{{ order.createdAt | date:'short' }}</td>
            <td>
              @for (item of order.items; track item.id) {
                {{ item.productNameSnapshot }} ({{ item.skuSnapshot }})
                @if (item.variantSizeSnapshot) { Size: {{ item.variantSizeSnapshot }} }
                @if (item.variantColorSnapshot) { Color: {{ item.variantColorSnapshot }} }
                × {{ item.quantity }}<br />
              }
            </td>
            <td>
              @if (order.status === 'CONFIRMED') {
                @if (order.paymentStatus === 'SUCCEEDED') {
                  <label>
                    Carrier
                    <input #carrier maxlength="80" autocomplete="organization" />
                  </label>
                  <label>
                    Tracking number
                    <input #trackingNumber maxlength="120" autocomplete="off" />
                  </label>
                  <button
                    type="button"
                    [disabled]="!carrier.value.trim() || !trackingNumber.value.trim()"
                    (click)="update(order.id, 'SHIPPED', carrier.value, trackingNumber.value)"
                  >
                    Mark shipped
                  </button>
                } @else {
                  <p>A successful payment is required before shipping.</p>
                }
                <button type="button" (click)="update(order.id, 'CANCELLED')">Cancel</button>
              } @else if (order.status === 'SHIPPED') {
                <button type="button" (click)="update(order.id, 'DELIVERED')">Deliver</button>
              } @else if (order.status === 'PENDING') {
                <button type="button" (click)="update(order.id, 'CONFIRMED')">Confirm</button>
              } @else {
                No actions
              }
            </td>
            <td>
              @if (order.returnRequest; as returnRequest) {
                <strong>{{ returnRequest.status }}</strong><br />
                {{ returnRequest.reason }}<br />
                @if (returnRequest.status === 'REQUESTED') {
                  <label>
                    Admin note
                    <textarea #returnNote maxlength="1000"></textarea>
                  </label>
                  <button type="button" (click)="reviewReturn(order.id, 'APPROVE', returnNote.value)">
                    Approve
                  </button>
                  <button type="button" (click)="reviewReturn(order.id, 'REJECT', returnNote.value)">
                    Reject
                  </button>
                } @else if (returnRequest.status === 'APPROVED') {
                  <button type="button" (click)="receiveAndInspect(order.id)">Received &amp; inspected</button>
                } @else if (returnRequest.adminNote) {
                  <br />Note: {{ returnRequest.adminNote }}
                }
              } @else {
                No return request
              }
            </td>
          </tr>
        } @empty {
          <tr><td colspan="9">No orders found.</td></tr>
        }
      </tbody>
    </table>
  `,
})
export class AdminOrdersComponent implements OnInit {
  private readonly orderService = inject(OrderService);
  readonly orders = signal<OrderResponse[]>([]);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.error.set(null);
    this.orderService.getOrders().subscribe({
      next: (rows) => this.orders.set(rows),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to load orders'),
    });
  }

  update(
    id: number,
    status: OrderStatus,
    carrier?: string,
    trackingNumber?: string,
  ): void {
    this.error.set(null);
    this.orderService.updateOrderStatus(id, status, carrier, trackingNumber).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to update order'),
    });
  }

  reviewReturn(id: number, decision: 'APPROVE' | 'REJECT', adminNote: string): void {
    this.error.set(null);
    this.orderService.reviewReturn(id, decision, adminNote).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to review return'),
    });
  }

  receiveAndInspect(id: number): void {
    this.error.set(null);
    this.orderService.receiveAndInspectReturn(id).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to inspect returned order'),
    });
  }
}
