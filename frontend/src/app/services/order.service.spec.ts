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
