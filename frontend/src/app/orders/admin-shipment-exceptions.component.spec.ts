import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AdminShipmentExceptionService } from '../services/admin-shipment-exception.service';
import { AdminShipmentExceptionsComponent } from './admin-shipment-exceptions.component';

describe('AdminShipmentExceptionsComponent', () => {
  const exception = {
    id: 21,
    orderId: 7,
    orderNumber: 'ORD-EXCEPTION',
    carrier: 'UPS',
    trackingNumber: '1Z123',
    trackingUrl: 'https://www.ups.com/track?tracknum=1Z123',
    occurredAt: '2026-12-22T12:00:00Z',
    location: 'Oakland, CA',
    resolvedAt: null,
    resolutionNote: null,
    resolvedBy: null,
  };

  it('loads open exceptions, records notes, and refreshes the queue', async () => {
    const service = {
      list: vi.fn()
        .mockReturnValueOnce(of({
          items: [exception], page: 0, size: 20, totalElements: 1, totalPages: 1,
        }))
        .mockReturnValueOnce(of({
          items: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
        })),
      resolve: vi.fn().mockReturnValue(of({
        ...exception,
        resolvedAt: '2026-12-23T10:00:00Z',
        resolutionNote: 'Carrier arranged a new delivery attempt.',
        resolvedBy: 'admin@example.com',
      })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminShipmentExceptionsComponent],
      providers: [{ provide: AdminShipmentExceptionService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminShipmentExceptionsComponent);
    fixture.detectChanges();

    expect(service.list).toHaveBeenCalledWith('OPEN', 0);
    expect(fixture.nativeElement.textContent).toContain('ORD-EXCEPTION');
    expect(fixture.nativeElement.textContent).toContain('Oakland, CA');
    expect(fixture.nativeElement.textContent).toContain('Track with carrier');
    fixture.componentInstance.resolve(exception, '  Carrier arranged a new delivery attempt.  ');
    fixture.detectChanges();

    expect(service.resolve).toHaveBeenCalledWith(21, 'Carrier arranged a new delivery attempt.');
    expect(service.list).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.textContent).toContain('marked resolved');
    expect(fixture.nativeElement.textContent).toContain('No open shipment exceptions.');
  });

  it('keeps stale-resolution conflicts visible without hiding them behind a reload', async () => {
    const service = {
      list: vi.fn().mockReturnValue(of({
        items: [exception], page: 0, size: 20, totalElements: 1, totalPages: 1,
      })),
      resolve: vi.fn().mockReturnValue(throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminShipmentExceptionsComponent],
      providers: [{ provide: AdminShipmentExceptionService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminShipmentExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.resolve(exception, 'Carrier arranged another attempt.');
    fixture.detectChanges();

    expect(service.list).toHaveBeenCalledTimes(1);
    expect(fixture.nativeElement.textContent).toContain(
      'This exception changed or was already resolved. Refresh the queue.',
    );
  });

  it('loads the resolved filter and shows administrator resolution details', async () => {
    const resolved = {
      ...exception,
      resolvedAt: '2026-12-23T10:00:00Z',
      resolutionNote: 'Carrier arranged a new delivery attempt.',
      resolvedBy: 'admin@example.com',
    };
    const service = {
      list: vi.fn()
        .mockReturnValueOnce(of({
          items: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
        }))
        .mockReturnValueOnce(of({
          items: [resolved], page: 0, size: 20, totalElements: 1, totalPages: 1,
        })),
      resolve: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [AdminShipmentExceptionsComponent],
      providers: [{ provide: AdminShipmentExceptionService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminShipmentExceptionsComponent);
    fixture.detectChanges();
    fixture.componentInstance.apply('RESOLVED');
    fixture.detectChanges();

    expect(service.list).toHaveBeenLastCalledWith('RESOLVED', 0);
    expect(fixture.nativeElement.textContent).toContain('Carrier arranged a new delivery attempt.');
    expect(fixture.nativeElement.textContent).toContain('admin@example.com');
    expect(fixture.nativeElement.textContent).not.toContain('Mark resolved');
  });
});
