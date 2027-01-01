import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { AdminFulfillmentService } from './admin-fulfillment.service';

describe('AdminFulfillmentService', () => {
  it('requests a paginated queue and submits the expected checklist state', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(AdminFulfillmentService);
    const http = TestBed.inject(HttpTestingController);
    service.list(2).subscribe();
    const queue = http.expectOne(request => request.url === `${environment.apiBaseUrl}/admin/orders/fulfillment`);
    expect(queue.request.params.get('page')).toBe('2');
    expect(queue.request.params.get('size')).toBe('20');
    queue.flush({});

    service.updateItem(4, {
      id: 9, sku: 'SKU', productName: 'Shirt', variantSize: null, variantColor: null, quantity: 2, packed: false,
    }, true).subscribe();
    const update = http.expectOne(`${environment.apiBaseUrl}/admin/orders/fulfillment/4/items/9`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ expectedPacked: false, packed: true });
    update.flush({});
    http.verify();
  });
});
