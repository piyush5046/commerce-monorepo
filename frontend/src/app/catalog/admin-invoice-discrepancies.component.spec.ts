import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { PurchaseInvoiceDiscrepancy, PurchasePage } from '../models/purchase-order.model';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { AdminInvoiceDiscrepanciesComponent } from './admin-invoice-discrepancies.component';

describe('AdminInvoiceDiscrepanciesComponent', () => {
  const line: PurchaseInvoiceDiscrepancy = {
    orderId: 7, supplier: 'Supplier', orderStatus: 'CANCELLED', orderLineId: 8, sku: 'SKU-1',
    productName: 'Chair', size: null, color: null, orderedQuantity: 3, receivedQuantity: 1,
    invoicedQuantity: '4294967294', exceedsReceived: true, exceedsOrdered: true,
    estimateCurrency: 'USD', estimatedUnitCost: '10.00', minComparableUnitCost: '9.00',
    maxComparableUnitCost: '12.50', belowEstimate: true, aboveEstimate: true,
    unknownEstimate: false, currencyMismatch: true,
  };
  const page: PurchasePage<PurchaseInvoiceDiscrepancy> = {
    items: [line], page: 0, size: 20, totalElements: 21, totalPages: 2,
  };

  it('renders exact values, discrepancies and an order link, and pages and filters results', async () => {
    const service = { invoiceDiscrepancies: vi.fn(() => of(page)) };
    await TestBed.configureTestingModule({
      imports: [AdminInvoiceDiscrepanciesComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInvoiceDiscrepanciesComponent);
    fixture.detectChanges();
    expect(service.invoiceDiscrepancies).toHaveBeenCalledWith(0, 'all');
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('4294967294');
    expect(text).toContain('9.00–12.50 USD');
    expect(text).toContain('Above estimate');
    expect(text).toContain('Currency mismatch');
    expect(fixture.nativeElement.querySelector('a[href*="orderId=7"]')).not.toBeNull();
    fixture.componentInstance.changePage(1);
    expect(service.invoiceDiscrepancies).toHaveBeenLastCalledWith(1, 'all');
    fixture.componentInstance.selectFilter('unknown');
    expect(service.invoiceDiscrepancies).toHaveBeenLastCalledWith(0, 'unknown');
  });

  it('ignores stale requests and allows retry after an error', async () => {
    const old = new Subject<PurchasePage<PurchaseInvoiceDiscrepancy>>();
    const service = { invoiceDiscrepancies: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => new Error('network'))).mockReturnValue(of(page)) };
    await TestBed.configureTestingModule({
      imports: [AdminInvoiceDiscrepanciesComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInvoiceDiscrepanciesComponent);
    fixture.detectChanges();
    fixture.componentInstance.selectFilter('price');
    old.next(page);
    fixture.detectChanges();
    expect(fixture.componentInstance.results()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Could not load');
    fixture.nativeElement.querySelector('[role="alert"] button').click();
    expect(service.invoiceDiscrepancies).toHaveBeenLastCalledWith(0, 'price');
    expect(fixture.componentInstance.results()).toEqual(page);
  });
});
