import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { OrderResponse } from '../models/order.model';
import { OrderService, OrderStatus } from '../services/order.service';

@Component({
  selector: 'app-admin-orders',
  standalone: true,
  imports: [CurrencyPipe, DatePipe],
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
          <th>Total</th>
          <th>Created</th>
          <th>Items</th>
          <th>Update status</th>
        </tr>
      </thead>
      <tbody>
        @for (order of orders(); track order.id) {
          <tr>
            <td>{{ order.orderNumber }}</td>
            <td>{{ order.status }}</td>
            <td>{{ order.totalAmount | currency }}</td>
            <td>{{ order.createdAt | date:'short' }}</td>
            <td>
              @for (item of order.items; track item.productId) {
                {{ item.productNameSnapshot }} × {{ item.quantity }}<br />
              }
            </td>
            <td>
              @if (order.status === 'CONFIRMED') {
                <button type="button" (click)="update(order.id, 'SHIPPED')">Ship</button>
                <button type="button" (click)="update(order.id, 'CANCELLED')">Cancel</button>
              } @else if (order.status === 'SHIPPED') {
                <button type="button" (click)="update(order.id, 'DELIVERED')">Deliver</button>
                <button type="button" (click)="update(order.id, 'CANCELLED')">Cancel</button>
              } @else if (order.status === 'PENDING') {
                <button type="button" (click)="update(order.id, 'CONFIRMED')">Confirm</button>
              } @else {
                No actions
              }
            </td>
          </tr>
        } @empty {
          <tr><td colspan="6">No orders found.</td></tr>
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

  update(id: number, status: OrderStatus): void {
    this.error.set(null);
    this.orderService.updateOrderStatus(id, status).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to update order'),
    });
  }
}
