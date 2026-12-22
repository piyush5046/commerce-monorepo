import { DecimalPipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { OrderStatus } from '../services/order.service';
import { SalesAnalyticsService, SalesDashboard } from '../services/sales-analytics.service';

@Component({
  selector: 'app-admin-sales',
  standalone: true,
  imports: [DecimalPipe],
  template: `
    <h2>Sales dashboard</h2>
    <p>Orders created within the selected UTC dates, shown using their current payment and order statuses.
      This is not a payment or refund activity report.</p>
    <form (submit)="$event.preventDefault(); applyDates(from.value, to.value)">
      <label>From (UTC) <input #from type="date" [value]="fromDate" required /></label>
      <label>Through (UTC) <input #to type="date" [value]="toDate" required /></label>
      <button type="submit">Apply dates</button>
    </form>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (loading()) {
      <p>Loading sales...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading sales</button>
    } @else if (dashboard(); as data) {
      <h3>{{ data.from }} to {{ data.to }} (UTC)</h3>
      <p>Orders: {{ data.orderCount }}</p>
      <h3>Current order statuses</h3>
      <ul>
        @for (status of statuses; track status) {
          <li>{{ status }}: {{ data.orderStatuses[status] }}</li>
        }
      </ul>
      @for (group of data.groups; track group.currency) {
      <h3>{{ group.currency ?? 'Unknown currency' }}</h3>
      @if (group.currency === null) {
        <p>Monetary totals are unavailable until these orders are reconciled individually.</p>
      }
      <ul>
        <li>Orders: {{ group.orderCount }}</li>
        <li>Paid orders, including refunded: {{ group.paidOrders }}</li>
        @if (group.currency !== null) {
          <li>Gross paid: {{ group.currency }} {{ group.grossPaid | number:'1.2-2' }}</li>
          <li>Completed refunds: {{ group.refundedOrders }} ({{ group.currency }} {{ group.refundedAmount | number:'1.2-2' }})</li>
          <li>Net paid after completed refunds: {{ group.currency }} {{ group.netPaid | number:'1.2-2' }}</li>
        } @else {
          <li>Completed refunds: {{ group.refundedOrders }}</li>
        }
        <li>Refunds pending: {{ group.pendingRefundOrders }}; refunds failed: {{ group.failedRefundOrders }}</li>
      </ul>
      <h4>Top 10 retained SKUs</h4>
      <p>Ranked by units from paid orders excluding completed refunds. Pending and failed refunds remain
        included. Merchandise totals are before order discounts, shipping and tax; names and SKUs are order snapshots.</p>
      <table border="1" cellpadding="8">
        <thead><tr><th>Product</th><th>SKU</th><th>Units</th><th>Merchandise total</th></tr></thead>
        <tbody>
          @for (product of group.topProducts; track $index) {
            <tr><td>{{ product.name }}</td><td>{{ product.sku }}</td><td>{{ product.units }}</td>
              <td>@if (group.currency !== null) { {{ group.currency }} {{ product.merchandiseAmount | number:'1.2-2' }} } @else { Unavailable }</td></tr>
          } @empty {
            <tr><td colspan="4">No retained paid products in this period.</td></tr>
          }
        </tbody>
      </table>
      } @empty {
        <p>No orders in this period.</p>
      }
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminSalesComponent implements OnInit, OnDestroy {
  private readonly sales = inject(SalesAnalyticsService);
  private request?: Subscription;
  private readonly today = new Date();
  toDate = this.today.toISOString().slice(0, 10);
  fromDate = new Date(this.today.getTime() - 29 * 86400000).toISOString().slice(0, 10);
  readonly statuses: OrderStatus[] = ['PENDING', 'CONFIRMED', 'SHIPPED', 'DELIVERED', 'CANCELLED'];
  readonly dashboard = signal<SalesDashboard | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void { this.load(); }
  ngOnDestroy(): void { this.request?.unsubscribe(); }

  applyDates(from: string, to: string): void {
    if (!from || !to || from > to) {
      this.error.set('Select a valid date range.');
      return;
    }
    this.fromDate = from;
    this.toDate = to;
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.request = this.sales.dashboard(this.fromDate, this.toDate).subscribe({
      next: (result) => {
        this.dashboard.set(result);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load sales. Check the date range and try again.');
      },
    });
  }
}
