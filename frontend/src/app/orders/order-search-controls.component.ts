import { Component, inject } from '@angular/core';
import { OrderSearchStore } from './order-search.store';

@Component({
  selector: 'app-order-search-controls',
  standalone: true,
  template: `
    <form (submit)="$event.preventDefault(); search.apply(query.value, status.value, payment.value, from.value, to.value)">
      <label>Order number <input #query type="search" maxlength="40" /></label>
      <label>Order status
        <select #status>
          <option value="">All statuses</option>
          <option value="PENDING">Pending</option>
          <option value="CONFIRMED">Confirmed</option>
          <option value="SHIPPED">Shipped</option>
          <option value="DELIVERED">Delivered</option>
          <option value="CANCELLED">Cancelled</option>
        </select>
      </label>
      <label>Payment status
        <select #payment>
          <option value="">All payments</option>
          <option value="NOT_PAID">No payment</option>
          <option value="PENDING">Pending</option>
          <option value="SUCCEEDED">Succeeded</option>
          <option value="FAILED">Failed</option>
          <option value="REFUND_PENDING">Refund pending</option>
          <option value="PARTIALLY_REFUNDED">Partially refunded</option>
          <option value="REFUNDED">Refunded</option>
          <option value="REFUND_FAILED">Refund failed</option>
        </select>
      </label>
      <label>From (UTC) <input #from type="date" min="0001-01-01" max="9998-12-31" /></label>
      <label>Through (UTC) <input #to type="date" min="0001-01-01" max="9998-12-31" /></label>
      <button type="submit">Apply filters</button>
    </form>
    @if (search.error()) { <p role="alert">{{ search.error() }}</p> }
    @if (search.loading()) {
      <p>Loading orders...</p>
    } @else if (search.loadFailed()) {
      <button type="button" (click)="search.load()">Retry loading orders</button>
    } @else if (search.result(); as page) {
      <p>{{ page.totalElements }} order(s) · Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="search.changePage(page.page - 1)" [disabled]="page.page === 0">Previous</button>
      <button type="button" (click)="search.changePage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next</button>
      <button type="button" (click)="search.load()">Refresh</button>
    }
  `,
})
export class OrderSearchControlsComponent {
  readonly search = inject(OrderSearchStore);
}
