import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { StoreCurrencyService } from '../services/store-currency.service';
import { CartService } from '../services/cart.service';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderResponse } from '../models/order.model';
import { OrderService } from '../services/order.service';
import { ProductReviewService } from '../services/product-review.service';
import { AdminOrdersComponent } from './admin-orders.component';
import { OrdersHistoryComponent } from './orders-history.component';
import { OrderReceiptComponent, receiptText } from './order-receipt.component';

describe('Order receipts', () => {
  const order: OrderResponse = {
    id: 8, orderNumber: 'ORD-8', idempotencyKey: 'secret-key', status: 'DELIVERED',
    paymentStatus: 'REFUNDED', currency: 'EUR', subtotalAmount: 25, discountAmount: 5, shippingAmount: 2,
    shippingOptionCode: 'STANDARD', taxAmount: 1.25, taxRate: 0.05, couponCode: 'SALE',
    totalAmount: 23.25, createdAt: '2026-01-02T03:04:05Z',
    items: [{ id: 1, productId: 7, skuSnapshot: 'SKU-1', productNameSnapshot: '<chair>\nInjected',
      quantity: 2, unitPriceSnapshot: 12.5, lineTotal: 25, reviewSubmitted: false,
      variantSizeSnapshot: 'M', variantColorSnapshot: 'Blue' }],
    shippingAddress: { label: 'Home', recipientName: 'Customer', phone: '555',
      addressLine1: '123 Main', addressLine2: null, city: 'Town', region: 'CA',
      postalCode: '90210', country: 'US' },
    returnRequest: { id: 1, orderId: 8, status: 'REFUNDED', reason: 'private reason',
      refundAmount: 23.25,
      items: [{ orderItemId: 1, productName: 'Chair', sku: 'SKU-1', quantity: 2 }],
      adminNote: 'private note', returnCarrier: 'UPS', returnTrackingNumber: '1ZRETURN123',
      returnTrackingUrl: 'https://www.ups.com/track?tracknum=1ZRETURN123',
      requestedAt: '2026-01-03T00:00:00Z',
      reviewedAt: null, receivedAt: null, completedAt: null },
  };

  it('formats snapshots, original totals and current refund status without exposing unrelated details', () => {
    const text = receiptText(order, new Date('2026-02-01T10:00:00Z'));
    expect(text).toContain('Ordered: 2026-01-02 03:04:05 UTC');
    expect(text).toContain('Payment status: REFUNDED');
    expect(text).toContain('Return status: REFUNDED');
    expect(text).toContain('<chair> Injected (SKU-1)');
    expect(text).toContain('Size: M | Color: Blue');
    expect(text).toContain('2 x 12.50 = 25.00');
    expect(text).toContain('Discount (SALE): -5.00');
    expect(text).toContain('Original order total: 23.25');
    expect(text).toContain('123 Main');
    expect(text).toContain('Currency: EUR');
    expect(text).toContain('not a balance after refunds');
    expect(text).not.toContain('secret-key');
    expect(text).not.toContain('private reason');
    expect(text).not.toContain('private note');
    const unpaid = receiptText({ ...order, paymentStatus: null, returnRequest: null, shippingAddress: null },
      new Date('2026-02-01T10:00:00Z'));
    expect(unpaid).toContain('Payment status: NOT PAID');
    expect(unpaid).toContain('SHIP TO\nNot available');
    const legacy = receiptText({ ...order, currency: null }, new Date('2026-02-01T10:00:00Z'));
    expect(legacy).toContain('Currency: unknown');
    expect(legacy).toContain('Currency was not recorded');
  });

  it('includes every return status when an order has multiple returns', () => {
    const text = receiptText({
      ...order,
      returnRequests: [
        order.returnRequest!,
        { ...order.returnRequest!, id: 2, status: 'REFUND_PENDING' },
      ],
    }, new Date('2026-02-01T10:00:00Z'));
    expect(text).toContain('Return #1 status: REFUNDED');
    expect(text).toContain('Return #2 status: REFUND_PENDING');
  });

  it('loads the authorized order and renders text safely', async () => {
    const params = new BehaviorSubject(convertToParamMap({ id: '8' }));
    const service = { getOrder: vi.fn(() => of(order)) };
    await TestBed.configureTestingModule({
      imports: [OrderReceiptComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { paramMap: params } },
        { provide: OrderService, useValue: service }, { provide: AuthService, useValue: { isAdmin: () => false } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrderReceiptComponent);
    fixture.detectChanges();
    expect(service.getOrder).toHaveBeenCalledWith(8);
    const pre = fixture.nativeElement.querySelector('pre') as HTMLPreElement;
    expect(pre.textContent).toContain('<chair> Injected');
    expect(pre.querySelector('chair')).toBeNull();
    params.next(convertToParamMap({ id: 'invalid' }));
    fixture.detectChanges();
    expect(fixture.componentInstance.error()).toContain('Invalid order ID');
    expect(fixture.nativeElement.querySelector('pre')).toBeNull();
    expect(service.getOrder).toHaveBeenCalledTimes(1);
  });

  it('ignores stale requests, reports access errors and retries', async () => {
    const params = new BehaviorSubject(convertToParamMap({ id: '8' }));
    const old = new Subject<OrderResponse>();
    const service = { getOrder: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => ({ status: 403 }))).mockReturnValue(of(order)) };
    await TestBed.configureTestingModule({
      imports: [OrderReceiptComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { paramMap: params } },
        { provide: OrderService, useValue: service }, { provide: AuthService, useValue: { isAdmin: () => true } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrderReceiptComponent);
    fixture.detectChanges();
    params.next(convertToParamMap({ id: '9' }));
    old.next(order);
    fixture.detectChanges();
    expect(fixture.componentInstance.text()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('do not have access');
    fixture.nativeElement.querySelector('button').click();
    expect(service.getOrder).toHaveBeenLastCalledWith(9);
    expect(fixture.componentInstance.text()).toContain('ORD-8');
  });

  it('downloads the displayed receipt as a text file and offers printing', async () => {
    const service = { getOrder: vi.fn(() => of(order)) };
    await TestBed.configureTestingModule({
      imports: [OrderReceiptComponent],
      providers: [provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '8' })) } },
        { provide: OrderService, useValue: service }, { provide: AuthService, useValue: { isAdmin: () => false } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrderReceiptComponent);
    fixture.detectChanges();
    vi.useFakeTimers();
    const createObjectURL = vi.fn(() => 'blob:receipt');
    const revokeObjectURL = vi.fn();
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL });
    const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      expect(this.download).toBe('order-8-receipt.txt');
      expect(this.href).toBe('blob:receipt');
    });
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    fixture.componentInstance.download();
    expect(createObjectURL).toHaveBeenCalledWith(expect.objectContaining({ type: 'text/plain;charset=utf-8' }));
    expect(clicked).toHaveBeenCalledOnce();
    vi.runAllTimers();
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:receipt');
    fixture.componentInstance.print();
    expect(print).toHaveBeenCalledOnce();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('links to receipts from customer and administrator order lists', async () => {
    const getActivity = vi.fn(() => of({ events: [], page: 0, hasNext: false }));
    await TestBed.configureTestingModule({
      imports: [OrdersHistoryComponent, AdminOrdersComponent],
      providers: [provideRouter([]),
        { provide: CartService, useValue: {} },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: AuthService, useValue: { isAdmin: () => true } },
        { provide: OrderService, useValue: {
          searchOrders: () => of({ orders: [order], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
          getActivity,
        } },
        { provide: ProductReviewService, useValue: {} }],
    }).compileComponents();
    for (const fixture of [TestBed.createComponent(OrdersHistoryComponent), TestBed.createComponent(AdminOrdersComponent)]) {
      fixture.detectChanges();
      const link = Array.from(fixture.nativeElement.querySelectorAll('a') as NodeListOf<HTMLAnchorElement>)
        .find(anchor => anchor.textContent?.includes('Receipt'));
      expect(link).toBeTruthy();
      expect(link!.textContent).toContain('Receipt');
      expect(link!.getAttribute('href')).toBe('/orders/8/receipt');
      expect(fixture.nativeElement.textContent).toContain('Return shipment: UPS · 1ZRETURN123');
      const returnTracking = Array.from(fixture.nativeElement.querySelectorAll('a') as NodeListOf<HTMLAnchorElement>)
        .find(anchor => anchor.textContent?.trim() === 'Track return');
      expect(returnTracking?.href).toBe('https://www.ups.com/track?tracknum=1ZRETURN123');
      const activity = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
        .find(button => button.textContent?.trim() === 'Activity');
      expect(activity).toBeTruthy();
      activity!.click();
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('No recorded activity');
    }
    expect(getActivity).toHaveBeenCalledTimes(2);
  });

  it('lets admins save return carrier tracking after approval', async () => {
    const approved: OrderResponse = {
      ...order,
      returnRequest: { ...order.returnRequest!, status: 'APPROVED' },
    };
    const service = {
      searchOrders: vi.fn(() => of({
        orders: [approved], page: 0, size: 20, totalElements: 1, totalPages: 1,
      })),
      updateReturnTracking: vi.fn(() => of(approved.returnRequest!)),
    };
    await TestBed.configureTestingModule({
      imports: [AdminOrdersComponent],
      providers: [provideRouter([]),
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: AuthService, useValue: { isAdmin: () => true } },
        { provide: OrderService, useValue: service },
        { provide: ProductReviewService, useValue: {} }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminOrdersComponent);
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('input[name="returnCarrier"]') as HTMLInputElement).value = ' FedEx ';
    (fixture.nativeElement.querySelector('input[name="returnTrackingNumber"]') as HTMLInputElement).value =
      ' 123456789 ';
    const save = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(button => button.textContent?.trim() === 'Save return tracking');
    expect(save).toBeTruthy();
    save!.click();

    expect(service.updateReturnTracking).toHaveBeenCalledWith(8, 1, 'FedEx', '123456789');
  });

  it('lets customers request a return for selected item quantities', async () => {
    const delivered: OrderResponse = { ...order, paymentStatus: 'SUCCEEDED', returnRequest: null };
    const service = {
      searchOrders: vi.fn(() => of({
        orders: [delivered], page: 0, size: 20, totalElements: 1, totalPages: 1,
      })),
      requestReturn: vi.fn(() => of(order.returnRequest!)),
    };
    await TestBed.configureTestingModule({
      imports: [OrdersHistoryComponent],
      providers: [provideRouter([]),
        { provide: CartService, useValue: {} },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: AuthService, useValue: { isAdmin: () => false } },
        { provide: OrderService, useValue: service },
        { provide: ProductReviewService, useValue: {} }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrdersHistoryComponent);
    fixture.detectChanges();
    const quantity = fixture.nativeElement.querySelector(
      '[aria-label="Return quantity for SKU-1"]',
    ) as HTMLInputElement;
    quantity.value = '1';
    quantity.dispatchEvent(new Event('input', { bubbles: true }));
    const reason = fixture.nativeElement.querySelector(
      '[aria-label="Return reason"]',
    ) as HTMLTextAreaElement;
    reason.value = 'One item arrived damaged.';
    fixture.detectChanges();
    const button = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(candidate => candidate.textContent?.trim() === 'Request selected items');
    expect(button).toBeTruthy();
    button!.click();

    expect(service.requestReturn).toHaveBeenCalledWith(
      8,
      'One item arrived damaged.',
      [{ orderItemId: 1, quantity: 1 }],
    );
  });

  it('applies filters in both order lists and keeps them after an action', async () => {
    const confirmed: OrderResponse = { ...order, status: 'CONFIRMED', paymentStatus: null };
    const searchOrders = vi.fn(() => of({
      orders: [confirmed], page: 0, size: 20, totalElements: 1, totalPages: 1,
    }));
    const service = {
      searchOrders,
      cancelOrder: vi.fn(() => of(confirmed)),
      updateOrderStatus: vi.fn(() => of(confirmed)),
    };
    await TestBed.configureTestingModule({
      imports: [OrdersHistoryComponent, AdminOrdersComponent],
      providers: [provideRouter([]),
        { provide: CartService, useValue: {} },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: AuthService, useValue: { isAdmin: () => true } },
        { provide: OrderService, useValue: service },
        { provide: ProductReviewService, useValue: {} }],
    }).compileComponents();
    for (const fixture of [TestBed.createComponent(OrdersHistoryComponent), TestBed.createComponent(AdminOrdersComponent)]) {
      fixture.detectChanges();
      const form = fixture.nativeElement.querySelector('form') as HTMLFormElement;
      (form.querySelector('input[type="search"]') as HTMLInputElement).value = 'ORD-8';
      const selects = form.querySelectorAll('select');
      selects[0].value = 'CONFIRMED';
      selects[1].value = 'NOT_PAID';
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      fixture.detectChanges();
      const filters = { q: 'ORD-8', status: 'CONFIRMED', paymentStatus: 'NOT_PAID', from: '', to: '' };
      expect(searchOrders).toHaveBeenLastCalledWith(filters, 0);
      const cancel = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
        .find(button => button.textContent?.trim() === 'Cancel');
      expect(cancel).toBeTruthy();
      cancel!.click();
      expect(searchOrders).toHaveBeenLastCalledWith(filters, 0);
      fixture.destroy();
    }
    expect(service.cancelOrder).toHaveBeenCalledWith(8);
    expect(service.updateOrderStatus).toHaveBeenCalledWith(8, 'CANCELLED', undefined, undefined);
  });
});
