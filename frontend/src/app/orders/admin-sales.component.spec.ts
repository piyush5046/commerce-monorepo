import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { SalesAnalyticsService, SalesDashboard } from '../services/sales-analytics.service';
import { AdminSalesComponent } from './admin-sales.component';

describe('AdminSalesComponent', () => {
  const dashboard: SalesDashboard = {
    from: '2026-01-01', to: '2026-01-31', orderCount: 2,
    orderStatuses: { PENDING: 0, CONFIRMED: 0, SHIPPED: 0, DELIVERED: 1, CANCELLED: 1 },
    groups: [{ currency: 'USD', orderCount: 2, paidOrders: 2,
    grossPaid: 30, refundedOrders: 1, refundedAmount: 10, netPaid: 20,
    pendingRefundOrders: 0, failedRefundOrders: 0,
    topProducts: [{ sku: 'CHAIR', name: 'Chair', units: 2, merchandiseAmount: 20 }],
    }],
  };

  it('displays the cohort and applies dates', async () => {
    const service = { dashboard: vi.fn(() => of(dashboard)) };
    await TestBed.configureTestingModule({
      imports: [AdminSalesComponent],
      providers: [{ provide: SalesAnalyticsService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminSalesComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('CHAIR');
    expect(fixture.nativeElement.textContent).toContain('20.00');
    fixture.componentInstance.applyDates('2026-01-01', '2026-01-31');
    expect(service.dashboard).toHaveBeenLastCalledWith('2026-01-01', '2026-01-31');
    fixture.componentInstance.applyDates('2026-02-01', '2026-01-01');
    expect(service.dashboard).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.error()).toContain('valid date range');
  });

  it('ignores stale requests and shows errors with retry', async () => {
    const old = new Subject<SalesDashboard>();
    const service = { dashboard: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => new Error('network'))).mockReturnValue(of(dashboard)) };
    await TestBed.configureTestingModule({
      imports: [AdminSalesComponent],
      providers: [{ provide: SalesAnalyticsService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminSalesComponent);
    fixture.detectChanges();
    fixture.componentInstance.applyDates('2026-01-01', '2026-01-31');
    old.next(dashboard);
    fixture.detectChanges();
    expect(fixture.componentInstance.dashboard()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Could not load sales');
    fixture.nativeElement.querySelector('button[type="button"]').click();
    expect(fixture.componentInstance.dashboard()).toEqual(dashboard);
  });

  it('shows separate currencies without monetary totals for unknown orders', async () => {
    const unknown = { ...dashboard.groups[0], currency: null, grossPaid: null, refundedAmount: null,
      netPaid: null, topProducts: [{ sku: 'LEGACY', name: 'Old item', units: 1, merchandiseAmount: null }] };
    const service = { dashboard: () => of({ ...dashboard, groups: [unknown, dashboard.groups[0]] }) };
    await TestBed.configureTestingModule({
      imports: [AdminSalesComponent],
      providers: [{ provide: SalesAnalyticsService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminSalesComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Unknown currency');
    expect(fixture.nativeElement.textContent).toContain('Monetary totals are unavailable');
    expect(fixture.nativeElement.textContent).toContain('USD 20.00');
    expect(fixture.nativeElement.textContent).toContain('Unavailable');
  });
});
