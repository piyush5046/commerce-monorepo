import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { OrderResponse } from '../models/order.model';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-orders-history',
  standalone: true,
  imports: [CurrencyPipe, DatePipe],
  template: `
    <h2>Orders History</h2>
    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>Order #</th>
          <th>Status</th>
          <th>Total</th>
          <th>Created</th>
          <th>Items</th>
          <th>Action</th>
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
              <ul>
                @for (item of order.items; track item.productId) {
                  <li>{{ item.skuSnapshot }} × {{ item.quantity }} @ {{ item.unitPriceSnapshot | currency }}</li>
                }
              </ul>
            </td>
            <td>
              @if (order.status === 'CONFIRMED' || order.status === 'SHIPPED') {
                <button type="button" (click)="cancel(order.id)">Cancel</button>
              }
            </td>
          </tr>
        } @empty {
          <tr><td colspan="6">No orders yet.</td></tr>
        }
      </tbody>
    </table>
  `,
})
export class OrdersHistoryComponent implements OnInit {
  private readonly orderService = inject(OrderService);
  readonly orders = signal<OrderResponse[]>([]);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.orderService.getOrders().subscribe({
      next: (rows) => this.orders.set(rows),
    });
  }

  cancel(id: number): void {
    this.orderService.cancelOrder(id).subscribe({
      next: () => this.reload(),
    });
  }
}