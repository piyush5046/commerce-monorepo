import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { SupplierCostSuggestionComponent } from './supplier-cost-suggestion.component';

describe('SupplierCostSuggestionComponent', () => {
  const cost = {
    orderId: 12, createdAt: '2026-01-01T00:00:00Z', currency: 'USD', unitCost: '0.00',
    status: 'OPEN' as const,
  };

  it('only applies a matching currency and discards suggestions after a supplier change', () => {
    const request = new Subject<{ suggestion: typeof cost | null }>();
    const orders = { costSuggestion: vi.fn().mockReturnValueOnce(request).mockReturnValue(of({ suggestion: cost })) };
    TestBed.configureTestingModule({
      imports: [SupplierCostSuggestionComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: orders }],
    });
    const fixture = TestBed.createComponent(SupplierCostSuggestionComponent);
    fixture.componentRef.setInput('supplierId', 7);
    fixture.componentRef.setInput('productId', 8);
    fixture.componentRef.setInput('sku', 'SKU-8');
    fixture.componentRef.setInput('currency', 'EUR');
    fixture.detectChanges();
    const selected = vi.fn();
    fixture.componentInstance.costSelected.subscribe(selected);
    fixture.componentInstance.load();
    fixture.componentRef.setInput('supplierId', 9);
    fixture.detectChanges();
    request.next({ suggestion: cost });
    expect(fixture.componentInstance.suggestion()).toBeNull();
    fixture.componentInstance.load();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('matching currency');
    fixture.componentInstance.apply(cost);
    expect(selected).not.toHaveBeenCalled();
    fixture.componentRef.setInput('currency', 'usd');
    fixture.detectChanges();
    fixture.componentInstance.apply(cost);
    expect(selected).toHaveBeenCalledWith(cost);
    expect(orders.costSuggestion).toHaveBeenLastCalledWith(9, 8);
  });

  it('surfaces missing history and lookup failures', () => {
    const orders = { costSuggestion: vi.fn()
      .mockReturnValueOnce(of({ suggestion: null }))
      .mockReturnValueOnce(throwError(() => new Error('unavailable'))) };
    TestBed.configureTestingModule({
      imports: [SupplierCostSuggestionComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: orders }],
    });
    const fixture = TestBed.createComponent(SupplierCostSuggestionComponent);
    fixture.componentRef.setInput('supplierId', 7);
    fixture.componentRef.setInput('productId', 8);
    fixture.componentRef.setInput('sku', 'SKU-8');
    fixture.detectChanges();
    fixture.componentInstance.load();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No previous cost');
    fixture.componentInstance.load();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=alert]').textContent).toContain('Could not load');
  });

  it('pages historical costs with order links and clears stale results when the supplier changes', () => {
    const pending = new Subject<{ items: typeof cost[]; page: number; size: number; totalElements: number; totalPages: number }>();
    const orders = { costHistory: vi.fn()
      .mockReturnValueOnce(of({ items: [cost], page: 0, size: 10, totalElements: 11, totalPages: 2 }))
      .mockReturnValueOnce(pending) };
    TestBed.configureTestingModule({
      imports: [SupplierCostSuggestionComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: orders }],
    });
    const fixture = TestBed.createComponent(SupplierCostSuggestionComponent);
    fixture.componentRef.setInput('supplierId', 7);
    fixture.componentRef.setInput('productId', 8);
    fixture.componentRef.setInput('sku', 'SKU-8');
    fixture.detectChanges();
    fixture.componentInstance.toggleHistory();
    fixture.detectChanges();
    expect(orders.costHistory).toHaveBeenCalledWith(7, 8, 0);
    expect(fixture.nativeElement.textContent).toContain('USD 0.00');
    expect(fixture.nativeElement.querySelector('a').getAttribute('href'))
      .toBe('/admin/purchase-orders?orderId=12');
    expect(fixture.nativeElement.querySelector('a').getAttribute('target')).toBe('_blank');
    const next = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(button => button.textContent?.trim() === 'Next costs')!;
    next.click();
    expect(orders.costHistory).toHaveBeenLastCalledWith(7, 8, 1);
    fixture.componentRef.setInput('supplierId', 9);
    fixture.detectChanges();
    pending.next({ items: [cost], page: 1, size: 10, totalElements: 11, totalPages: 2 });
    expect(fixture.componentInstance.history()).toBeNull();
    expect(fixture.componentInstance.historyVisible()).toBe(false);
  });

  it('allows retrying a failed history page and displays an empty history', () => {
    const orders = { costHistory: vi.fn()
      .mockReturnValueOnce(throwError(() => new Error('unavailable')))
      .mockReturnValueOnce(of({ items: [], page: 0, size: 10, totalElements: 0, totalPages: 0 })) };
    TestBed.configureTestingModule({
      imports: [SupplierCostSuggestionComponent],
      providers: [provideRouter([]), { provide: PurchaseOrderService, useValue: orders }],
    });
    const fixture = TestBed.createComponent(SupplierCostSuggestionComponent);
    fixture.componentRef.setInput('supplierId', 7);
    fixture.componentRef.setInput('productId', 8);
    fixture.componentRef.setInput('sku', 'SKU-8');
    fixture.detectChanges();
    fixture.componentInstance.toggleHistory();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=alert]').textContent).toContain('Could not load cost history');
    fixture.componentInstance.loadHistory(0);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No cost history');
  });
});
