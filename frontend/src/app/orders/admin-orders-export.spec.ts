import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderService } from '../services/order.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { AdminOrdersComponent } from './admin-orders.component';

describe('Admin order export', () => {
  const page = { orders: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };

  it('downloads the applied filters, not unsubmitted edits, and prevents duplicate exports', async () => {
    const request = new Subject<Blob>();
    const service = { searchOrders: vi.fn(() => of(page)), exportOrders: vi.fn(() => request) };
    await TestBed.configureTestingModule({
      imports: [AdminOrdersComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: { isAdmin: () => true } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: OrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminOrdersComponent);
    fixture.detectChanges();
    const form = fixture.nativeElement.querySelector('form') as HTMLFormElement;
    const query = form.querySelector('input[type="search"]') as HTMLInputElement;
    query.value = ' applied ';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    query.value = 'not applied';
    fixture.detectChanges();
    const button = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(element => element.textContent?.includes('Export applied filters'))!;
    button.click();
    fixture.detectChanges();
    expect(service.exportOrders).toHaveBeenCalledWith(
      { q: 'applied', status: '', paymentStatus: '', from: '', to: '' },
    );
    expect(button.disabled).toBe(true);
    fixture.componentInstance.exportOrders();
    expect(service.exportOrders).toHaveBeenCalledTimes(1);

    vi.useFakeTimers();
    const createObjectURL = vi.fn(() => 'blob:orders');
    const revokeObjectURL = vi.fn();
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL });
    const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      expect(this.download).toBe('orders.csv');
      expect(this.href).toBe('blob:orders');
    });
    const blob = new Blob(['csv'], { type: 'text/csv' });
    request.next(blob);
    request.complete();
    expect(createObjectURL).toHaveBeenCalledWith(blob);
    expect(clicked).toHaveBeenCalledOnce();
    vi.runAllTimers();
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:orders');
    expect(fixture.componentInstance.exporting()).toBe(false);
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('surfaces export errors and disables export for invalid or failed searches', async () => {
    const service = { searchOrders: vi.fn().mockReturnValueOnce(of(page))
      .mockReturnValueOnce(throwError(() => new Error('search failed'))),
      exportOrders: vi.fn(() => throwError(() => new Error('export failed'))) };
    await TestBed.configureTestingModule({
      imports: [AdminOrdersComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: { isAdmin: () => true } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: OrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminOrdersComponent);
    fixture.detectChanges();
    fixture.componentInstance.exportOrders();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Could not export orders');
    expect(fixture.componentInstance.exporting()).toBe(false);
    fixture.componentInstance.search.apply('', '', '', '2026-02-01', '2026-01-01');
    fixture.componentInstance.exportOrders();
    expect(service.exportOrders).toHaveBeenCalledTimes(1);
    fixture.componentInstance.search.load();
    fixture.detectChanges();
    const button = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find(element => element.textContent?.includes('Export applied filters'))!;
    expect(button.disabled).toBe(true);
    fixture.componentInstance.exportOrders();
    expect(service.exportOrders).toHaveBeenCalledTimes(1);
  });

  it('does not expose the control to non-admins', async () => {
    await TestBed.configureTestingModule({
      imports: [AdminOrdersComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: { isAdmin: () => false } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: OrderService, useValue: { searchOrders: () => of(page) } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminOrdersComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Export applied filters');
  });
});
