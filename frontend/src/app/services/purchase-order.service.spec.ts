import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { PurchaseOrderService } from './purchase-order.service';

describe('PurchaseOrderService', () => {
  it('submits guarded receipts and pages receipt history', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    const request = { lineId: 3, requestKey: 'key', expectedReceived: 2, quantity: 4 };
    service.receive(7, request).subscribe();
    const receive = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders/7/receipts`);
    expect(receive.request.method).toBe('POST');
    expect(receive.request.body).toEqual(request);
    receive.flush({});
    service.receipts(7, 2).subscribe();
    const history = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders/7/receipts`);
    expect(history.request.params.get('page')).toBe('2');
    history.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });
});
