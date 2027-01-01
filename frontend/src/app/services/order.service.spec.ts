import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { OrderService } from './order.service';

describe('OrderService export', () => {
  it('requests a CSV blob with the applied filters and no pagination', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);
    const filters = { q: 'ORD', status: 'SHIPPED' as const, paymentStatus: 'NOT_PAID' as const, from: '', to: '' };
    service.exportOrders(filters).subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/orders/export`);
    expect(request.request.method).toBe('GET');
    expect(request.request.responseType).toBe('blob');
    expect(request.request.params.get('q')).toBe('ORD');
    expect(request.request.params.get('paymentStatus')).toBe('NOT_PAID');
    expect(request.request.params.has('page')).toBe(false);
    request.flush(new Blob(['csv']));
    http.verify();
  });

  it('submits customer return tracking and confirms receipt through their dedicated endpoints', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);

    service.submitReturnTracking(12, 34, 'UPS', '1ZRETURN123').subscribe();
    const trackingRequest = http.expectOne(
      `${environment.apiBaseUrl}/orders/12/returns/34/tracking`,
    );
    expect(trackingRequest.request.method).toBe('POST');
    expect(trackingRequest.request.body).toEqual({ carrier: 'UPS', trackingNumber: '1ZRETURN123' });
    trackingRequest.flush({});

    service.confirmReturnReceived(12, 34).subscribe();
    const receiptRequest = http.expectOne(
      `${environment.apiBaseUrl}/orders/12/returns/34/confirm-receipt`,
    );
    expect(receiptRequest.request.method).toBe('POST');
    receiptRequest.flush({});
    http.verify();
  });

  it('submits an exchange product id with the selected return item', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);

    service.requestReturn(12, 'Wrong size', [{ orderItemId: 34, quantity: 1 }], 56).subscribe();
    const request = http.expectOne(`${environment.apiBaseUrl}/orders/12/returns`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      reason: 'Wrong size',
      items: [{ orderItemId: 34, quantity: 1 }],
      exchangeProductId: 56,
    });
    request.flush({});
    http.verify();
  });

  it('sends guest return credentials in headers for requests and tracking', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);

    service.requestGuestReturn('guest-secret', 'Damaged', [{ orderItemId: 34, quantity: 1 }]).subscribe();
    const request = http.expectOne(`${environment.apiBaseUrl}/guest-orders/returns`);
    expect(request.request.headers.get('X-Guest-Order-Token')).toBe('guest-secret');
    expect(request.request.body).toEqual({ reason: 'Damaged', items: [{ orderItemId: 34, quantity: 1 }] });
    request.flush({});

    service.submitGuestReturnTracking('guest-secret', 12, 'UPS', '123').subscribe();
    const tracking = http.expectOne(`${environment.apiBaseUrl}/guest-orders/returns/12/tracking`);
    expect(tracking.request.headers.get('X-Guest-Order-Token')).toBe('guest-secret');
    expect(tracking.request.body).toEqual({ carrier: 'UPS', trackingNumber: '123' });
    tracking.flush({});
    http.verify();
  });

  it('uses the dedicated admin endpoints to update, refund, and ship exchanges', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);

    service.updateReturnExchange(12, 34, 56).subscribe();
    const updateRequest = http.expectOne(`${environment.apiBaseUrl}/orders/12/returns/34/exchange`);
    expect(updateRequest.request.method).toBe('PATCH');
    expect(updateRequest.request.body).toEqual({ productId: 56 });
    updateRequest.flush({});

    service.refundReturnExchange(12, 34).subscribe();
    const refundRequest = http.expectOne(`${environment.apiBaseUrl}/orders/12/returns/34/exchange/refund`);
    expect(refundRequest.request.method).toBe('POST');
    refundRequest.flush({});

    service.shipReturnExchange(12, 34, 'UPS', '1ZEXCHANGE').subscribe();
    const shipRequest = http.expectOne(`${environment.apiBaseUrl}/orders/12/returns/34/exchange/shipped`);
    expect(shipRequest.request.method).toBe('POST');
    expect(shipRequest.request.body).toEqual({ carrier: 'UPS', trackingNumber: '1ZEXCHANGE' });
    shipRequest.flush({});
    http.verify();
  });

  it('lists the admin return queue with the selected status and page', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(OrderService);
    const http = TestBed.inject(HttpTestingController);

    service.listAdminReturns('IN_TRANSIT', 2).subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/returns`);
    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('status')).toBe('IN_TRANSIT');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('20');
    request.flush({
      items: [], counts: {}, overdueCount: 0, page: 2, size: 20, totalElements: 0, totalPages: 0,
    });
    http.verify();
  });
});
