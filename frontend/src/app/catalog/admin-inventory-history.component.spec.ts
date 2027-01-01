import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of, Subject, throwError } from 'rxjs';
import { InventoryMovementPage } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { AdminInventoryHistoryComponent } from './admin-inventory-history.component';

describe('AdminInventoryHistoryComponent', () => {
  const page: InventoryMovementPage = {
    page: 0, size: 20, totalElements: 1, totalPages: 1,
    items: [{
      id: 1, productId: 7, sku: 'CHAIR-BLUE', productName: 'Chair', previousStock: 5, newStock: 3,
      change: -2, reason: 'ORDER_PLACED', orderId: 4, orderNumber: 'ORD-123', purchaseOrderId: null, cycleCountId: null, purchaseOrderReceiptId: null,
      actor: 'buyer@example.com', createdAt: '2026-01-02T00:00:00Z',
    }],
  };

  it('loads a SKU history and displays the movement details', async () => {
    const params = new BehaviorSubject(convertToParamMap({ productId: '7' }));
    const service = { getInventoryMovements: vi.fn(() => of(page)) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryHistoryComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { queryParamMap: params } },
        { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryHistoryComponent);
    fixture.detectChanges();
    expect(service.getInventoryMovements).toHaveBeenCalledWith(7, 0);
    expect(fixture.nativeElement.textContent).toContain('CHAIR-BLUE');
    expect(fixture.nativeElement.textContent).toContain('Order placed');
    expect(fixture.nativeElement.textContent).toContain('buyer@example.com');
    expect(fixture.nativeElement.textContent).toContain('ORD-123');
    params.next(convertToParamMap({}));
    expect(service.getInventoryMovements).toHaveBeenLastCalledWith(null, 0);
    params.next(convertToParamMap({ productId: '-1' }));
    expect(fixture.componentInstance.error()).toContain('Invalid');
    expect(service.getInventoryMovements).toHaveBeenCalledTimes(2);
  });

  it('ignores stale requests and retries failures', async () => {
    const params = new BehaviorSubject(convertToParamMap({ productId: '7' }));
    const old = new Subject<InventoryMovementPage>();
    const service = { getInventoryMovements: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => new Error('network'))).mockReturnValue(of(page)) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryHistoryComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { queryParamMap: params } },
        { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryHistoryComponent);
    fixture.detectChanges();
    params.next(convertToParamMap({}));
    old.next(page);
    fixture.detectChanges();
    expect(fixture.componentInstance.history()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Could not load');
    fixture.nativeElement.querySelector('button').click();
    expect(fixture.componentInstance.history()).toEqual(page);
  });

  it('shows a receipt reversal linked to its purchase order', async () => {
    const params = new BehaviorSubject(convertToParamMap({}));
    const service = { getInventoryMovements: vi.fn(() => of({ ...page, items: [{ ...page.items[0],
      reason: 'PURCHASE_RECEIPT_REVERSED' as const, purchaseOrderId: 42, purchaseOrderReceiptId: 9,
    }] })) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryHistoryComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { queryParamMap: params } },
        { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryHistoryComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Purchase receipt reversed');
    expect(fixture.nativeElement.textContent).toContain('Receipt #9');
    expect(fixture.nativeElement.querySelector('a[href*="orderId=42"]')).not.toBeNull();
  });
});
