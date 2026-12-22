import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { OrderResponse, OrderSearchPage } from '../models/order.model';
import { OrderService } from '../services/order.service';
import { OrderSearchStore } from './order-search.store';

describe('OrderSearchStore', () => {
  const order: OrderResponse = {
    id: 1, orderNumber: 'ORD-1', idempotencyKey: 'key', status: 'CONFIRMED', paymentStatus: null,
    currency: 'USD', subtotalAmount: 10, discountAmount: 0, shippingAmount: 0, shippingOptionCode: 'STANDARD',
    taxAmount: 0, taxRate: 0, couponCode: null, totalAmount: 10, createdAt: '2026-01-01T00:00:00Z',
    items: [], shippingAddress: null,
  };
  const page = (number: number, totalPages = 2): OrderSearchPage => ({
    orders: [order], page: number, size: 20, totalElements: 21, totalPages,
  });

  it('applies filters, pages, preserves them on refresh and returns to a valid page', () => {
    const service = { searchOrders: vi.fn().mockReturnValueOnce(of(page(0)))
      .mockReturnValueOnce(of(page(0))).mockReturnValueOnce(of(page(1)))
      .mockReturnValueOnce(of({ orders: [], page: 1, size: 20, totalElements: 1, totalPages: 1 }))
      .mockReturnValueOnce(of(page(0, 1))) };
    TestBed.configureTestingModule({ providers: [OrderSearchStore, { provide: OrderService, useValue: service }] });
    const store = TestBed.inject(OrderSearchStore);
    store.load();
    store.apply(' ord ', 'SHIPPED', 'NOT_PAID', '2026-01-01', '2026-01-31');
    const filters = { q: 'ord', status: 'SHIPPED', paymentStatus: 'NOT_PAID', from: '2026-01-01', to: '2026-01-31' };
    expect(service.searchOrders).toHaveBeenLastCalledWith(filters, 0);
    const snapshot = store.appliedFilters();
    snapshot.q = 'changed';
    expect(store.appliedFilters()).toEqual(filters);
    store.changePage(1);
    expect(service.searchOrders).toHaveBeenLastCalledWith(filters, 1);
    store.load();
    expect(service.searchOrders).toHaveBeenLastCalledWith(filters, 0);
    expect(store.result()?.page).toBe(0);
    expect(store.loading()).toBe(false);
    const calls = service.searchOrders.mock.calls.length;
    store.apply('', '', '', '2026-02-01', '2026-01-01');
    expect(store.error()).toContain('valid UTC date range');
    expect(service.searchOrders).toHaveBeenCalledTimes(calls);
  });

  it('ignores stale requests and surfaces errors with a retry', () => {
    const old = new Subject<OrderSearchPage>();
    const service = { searchOrders: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => new Error('network'))).mockReturnValueOnce(of(page(0))) };
    TestBed.configureTestingModule({ providers: [OrderSearchStore, { provide: OrderService, useValue: service }] });
    const store = TestBed.inject(OrderSearchStore);
    store.load();
    store.apply('new', '', '', '', '');
    old.next(page(0));
    expect(store.result()).toBeNull();
    expect(store.loadFailed()).toBe(true);
    expect(store.error()).toContain('Could not load orders');
    store.load();
    expect(store.loadFailed()).toBe(false);
    expect(service.searchOrders).toHaveBeenLastCalledWith(
      { q: 'new', status: '', paymentStatus: '', from: '', to: '' }, 0,
    );
    expect(store.result()?.orders).toHaveLength(1);
  });
});
