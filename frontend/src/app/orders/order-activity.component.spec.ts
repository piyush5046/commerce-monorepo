import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { OrderTimeline } from '../models/order.model';
import { OrderService } from '../services/order.service';
import { OrderActivityComponent } from './order-activity.component';

describe('OrderActivityComponent', () => {
  const first: OrderTimeline = {
    page: 0, hasNext: true,
    events: [{ id: 1, category: 'ORDER', status: 'CREATED', actor: 'admin@example.com',
      createdAt: '2026-01-01T10:00:00Z' }],
  };

  it('loads activity, hides actors from customers and paginates with retry', async () => {
    const service = { getActivity: vi.fn().mockReturnValueOnce(of(first))
      .mockReturnValueOnce(throwError(() => new Error('network')))
      .mockReturnValueOnce(of({ page: 1, hasNext: false, events: [] })) };
    await TestBed.configureTestingModule({
      imports: [OrderActivityComponent],
      providers: [{ provide: OrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrderActivityComponent);
    fixture.componentRef.setInput('orderId', 7);
    fixture.detectChanges();
    expect(service.getActivity).toHaveBeenCalledWith(7, 0);
    expect(fixture.nativeElement.textContent).toContain('ORDER: created');
    expect(fixture.nativeElement.textContent).not.toContain('admin@example.com');
    fixture.componentInstance.load(1);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Could not load order activity');
    fixture.nativeElement.querySelector('button').click();
    fixture.detectChanges();
    expect(service.getActivity).toHaveBeenLastCalledWith(7, 1);
    expect(fixture.nativeElement.textContent).toContain('No recorded activity');
  });

  it('shows actors to admins and ignores cancelled requests', async () => {
    const pending = new Subject<OrderTimeline>();
    const service = { getActivity: vi.fn().mockReturnValueOnce(pending).mockReturnValueOnce(of(first)) };
    await TestBed.configureTestingModule({
      imports: [OrderActivityComponent],
      providers: [{ provide: OrderService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(OrderActivityComponent);
    fixture.componentRef.setInput('orderId', 7);
    fixture.componentRef.setInput('showActor', true);
    fixture.detectChanges();
    fixture.componentInstance.load(0);
    pending.next({ page: 0, hasNext: false, events: [] });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('admin@example.com');
    fixture.destroy();
  });
});
