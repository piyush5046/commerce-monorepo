import { DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { OrderSearchFilters, OrderSearchPage } from '../models/order.model';
import { OrderService } from '../services/order.service';

const ORDER_STATUSES = ['', 'PENDING', 'CONFIRMED', 'SHIPPED', 'DELIVERED', 'CANCELLED'] as const;
const PAYMENT_STATUSES = ['', 'NOT_PAID', 'PENDING', 'SUCCEEDED', 'FAILED',
  'REFUND_PENDING', 'PARTIALLY_REFUNDED', 'REFUNDED', 'REFUND_FAILED'] as const;

@Injectable()
export class OrderSearchStore {
  private readonly orderService = inject(OrderService);
  private request?: Subscription;
  private filters: OrderSearchFilters = { q: '', status: '', paymentStatus: '', from: '', to: '' };
  private page = 0;
  readonly result = signal<OrderSearchPage | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly loadFailed = signal(false);

  constructor() {
    inject(DestroyRef).onDestroy(() => this.request?.unsubscribe());
  }

  appliedFilters(): OrderSearchFilters {
    return { ...this.filters };
  }

  apply(q: string, orderStatus: string, paymentStatus: string, from: string, to: string): void {
    const status = ORDER_STATUSES.find(value => value === orderStatus);
    const payment = PAYMENT_STATUSES.find(value => value === paymentStatus);
    if (status === undefined || payment === undefined || q.length > 40 || (from && to && from > to)) {
      this.error.set('Enter valid order filters and a valid UTC date range.');
      return;
    }
    this.filters = { q: q.trim(), status, paymentStatus: payment, from, to };
    this.page = 0;
    this.load();
  }

  changePage(page: number): void {
    const result = this.result();
    if (page < 0 || !result || page >= result.totalPages) return;
    this.page = page;
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.request = this.orderService.searchOrders(this.filters, this.page).subscribe({
      next: result => {
        if (result.orders.length === 0 && result.page > 0) {
          this.page = Math.max(0, result.totalPages - 1);
          this.load();
          return;
        }
        this.result.set(result);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load orders. Please retry.');
      },
    });
  }
}
