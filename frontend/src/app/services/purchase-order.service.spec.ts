import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { PurchaseOrderService } from './purchase-order.service';

describe('PurchaseOrderService', () => {
  it('requests a page of history for the selected supplier and SKU', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    service.costHistory(7, 8, 2).subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders/cost-history`);
    expect(request.request.params.get('supplierId')).toBe('7');
    expect(request.request.params.get('productId')).toBe('8');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('10');
    request.flush({ items: [], page: 2, size: 10, totalElements: 0, totalPages: 0 });
    http.verify();
  });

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

  it('submits a full receipt reversal with its reason', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(PurchaseOrderService).reverseReceipt(7, 9, 'Incorrect count').subscribe();
    const request = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders/7/receipts/9/reverse`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ reason: 'Incorrect count' });
    request.flush({});
    http.verify();
  });

  it('records and voids invoices and loads reconciliation and paginated history', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    const base = `${environment.apiBaseUrl}/admin/purchase-orders/7`;
    const invoice = { requestKey: 'key', invoiceNumber: 'INV', invoiceDate: '2026-01-02', currency: 'USD',
      lines: [{ orderLineId: 3, quantity: 2, unitCost: '12.50' }] };
    service.recordInvoice(7, invoice).subscribe();
    const create = http.expectOne(`${base}/invoices`);
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(invoice);
    create.flush({});
    service.voidInvoice(7, 9, 'Correction').subscribe();
    const voidRequest = http.expectOne(`${base}/invoices/9/void`);
    expect(voidRequest.request.body).toEqual({ reason: 'Correction' });
    voidRequest.flush({});
    service.invoiceReconciliation(7).subscribe();
    http.expectOne(`${base}/invoice-reconciliation`).flush([]);
    service.invoices(7, 2).subscribe();
    const history = http.expectOne(request => request.url === `${base}/invoices`);
    expect(history.request.params.get('page')).toBe('2');
    expect(history.request.params.get('size')).toBe('20');
    history.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });

  it('requests a filtered page of invoice discrepancies', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(PurchaseOrderService).invoiceDiscrepancies(2, 'currency').subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders/invoice-discrepancies`);
    expect(request.request.params.get('type')).toBe('currency');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('20');
    request.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });

  it('sends expected dates and pages incoming SKU orders', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    service.create('Supplier', [{ productId: 3, quantity: 2 }], '2099-01-01').subscribe();
    const create = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders`);
    expect(create.request.body.expectedArrivalDate).toBe('2099-01-01');
    create.flush({});
    service.create(null, [{ productId: 3, quantity: 2 }], null, 9).subscribe();
    const linked = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders`);
    expect(linked.request.body).toEqual({ supplier: null, supplierId: 9,
      lines: [{ productId: 3, quantity: 2 }], expectedArrivalDate: null });
    linked.flush({});
    service.updateArrival(7, '2099-01-01', null).subscribe();
    const update = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders/7/expected-arrival`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ expectedDate: '2099-01-01', enabled: false, expectedArrivalDate: null });
    update.flush({});
    service.incoming(3, 1).subscribe();
    const incoming = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders/incoming`);
    expect(incoming.request.params.get('productId')).toBe('3');
    expect(incoming.request.params.get('page')).toBe('1');
    incoming.flush({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });

  it('requests the selected order filter and page', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    service.list(2, 'overdue').subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders`);
    expect(request.request.params.get('status')).toBe('overdue');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('20');
    request.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });

  it('records and pages supplier follow-ups', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    service.addFollowUp(7, 'Called supplier').subscribe();
    const create = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders/7/follow-ups`);
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ note: 'Called supplier' });
    create.flush({});
    service.followUps(7, 2).subscribe();
    const history = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders/7/follow-ups`);
    expect(history.request.params.get('page')).toBe('2');
    expect(history.request.params.get('size')).toBe('20');
    history.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });

  it('updates reminders with the expected date and requests the due queue', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(PurchaseOrderService);
    service.updateFollowUpReminder(7, '2026-01-01', null).subscribe();
    const update = http.expectOne(`${environment.apiBaseUrl}/admin/purchase-orders/7/follow-up-reminder`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ expectedDate: '2026-01-01', enabled: false, nextFollowUpDate: null });
    update.flush({});
    service.list(1, 'follow-up-due').subscribe();
    const queue = http.expectOne(req => req.url === `${environment.apiBaseUrl}/admin/purchase-orders`);
    expect(queue.request.params.get('status')).toBe('follow-up-due');
    expect(queue.request.params.get('page')).toBe('1');
    queue.flush({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });
});
