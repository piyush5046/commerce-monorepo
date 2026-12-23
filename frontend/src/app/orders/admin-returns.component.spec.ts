import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { StoreCurrencyService } from '../services/store-currency.service';
import { OrderService } from '../services/order.service';
import { ProductService } from '../services/product.service';
import { AdminReturnQueueItem, AdminReturnQueuePage } from '../models/admin-return-queue.model';
import { AdminReturnsComponent } from './admin-returns.component';

describe('AdminReturnsComponent', () => {
  const queueItem: AdminReturnQueueItem = {
    orderId: 7,
    orderNumber: 'ORD-RETURN-7',
    currency: 'USD',
    customerName: 'Taylor Customer',
    customerEmail: 'customer@example.com',
    returnRequest: {
      id: 21,
      orderId: 7,
      status: 'IN_TRANSIT',
      reason: 'Item arrived damaged.',
      refundAmount: 25,
      items: [{ orderItemId: 2, productName: 'Item', sku: 'SKU-7', quantity: 1 }],
      adminNote: null,
      returnCarrier: 'UPS',
      returnTrackingNumber: '1ZRETURN123',
      returnTrackingUrl: null,
      requestedAt: '2026-12-22T12:00:00Z',
      reviewedAt: null,
      receivedAt: null,
      completedAt: null,
    },
    slaDueAt: '2026-12-20T12:00:00Z',
    slaOverdue: true,
  };
  const page: AdminReturnQueuePage = {
    items: [queueItem],
    counts: { REQUESTED: 2, IN_TRANSIT: 1, RECEIVED: 1 },
    overdueCount: 1,
    page: 0,
    size: 20,
    totalElements: 1,
    totalPages: 1,
  };

  it('shows workflow counts, filters the queue, and confirms receipt', async () => {
    const service = {
      listAdminReturns: vi.fn().mockReturnValue(of(page)),
      confirmReturnReceived: vi.fn().mockReturnValue(of(queueItem.returnRequest)),
      reviewReturn: vi.fn(),
      receiveAndInspectReturn: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [AdminReturnsComponent],
      providers: [
        provideRouter([]),
        { provide: OrderService, useValue: service },
        { provide: ProductService, useValue: { getVariants: vi.fn().mockReturnValue(of([])) } },
        { provide: StoreCurrencyService, useValue: { currency: () => 'USD' } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminReturnsComponent);
    fixture.detectChanges();

    expect(service.listAdminReturns).toHaveBeenCalledWith('', 0);
    expect(fixture.nativeElement.textContent).toContain('Awaiting review: 2');
    expect(fixture.nativeElement.textContent).toContain('In transit: 1');
    expect(fixture.nativeElement.textContent).toContain('Awaiting inspection: 1');
    expect(fixture.nativeElement.textContent).toContain('Overdue returns: 1');
    expect(fixture.nativeElement.textContent).toContain('Overdue');
    expect(fixture.nativeElement.textContent).toContain('ORD-RETURN-7');
    expect(fixture.nativeElement.textContent).toContain('1ZRETURN123');

    fixture.componentInstance.applyStatus('IN_TRANSIT');
    expect(service.listAdminReturns).toHaveBeenLastCalledWith('IN_TRANSIT', 0);
    fixture.componentInstance.confirmReceipt(queueItem);
    fixture.detectChanges();
    expect(service.confirmReturnReceived).toHaveBeenCalledWith(7, 21);
    expect(fixture.nativeElement.textContent).toContain('Receipt confirmed for return #21.');
  });
});
