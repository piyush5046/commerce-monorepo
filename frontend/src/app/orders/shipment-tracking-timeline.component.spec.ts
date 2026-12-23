import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ShipmentTrackingTimeline } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';

describe('ShipmentTrackingTimelineComponent', () => {
  const timeline: ShipmentTrackingTimeline = {
    page: 0,
    hasNext: true,
    events: [{
      id: 1,
      status: 'OUT_FOR_DELIVERY',
      occurredAt: '2026-12-22T11:00:00Z',
      location: 'Oakland, CA',
    }],
  };

  it('loads and displays carrier milestones with their location', async () => {
    const orders = {
      getShipmentEvents: vi.fn().mockReturnValue(of(timeline)),
    };
    const cart = { getGuestShipmentEvents: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [ShipmentTrackingTimelineComponent],
      providers: [
        { provide: OrderService, useValue: orders },
        { provide: CartService, useValue: cart },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ShipmentTrackingTimelineComponent);
    fixture.componentRef.setInput('orderId', 7);
    fixture.detectChanges();

    expect(orders.getShipmentEvents).toHaveBeenCalledWith(7, 0);
    expect(fixture.nativeElement.textContent).toContain('out for delivery');
    expect(fixture.nativeElement.textContent).toContain('Oakland, CA');
    fixture.nativeElement.querySelectorAll('button')[1].click();
    expect(orders.getShipmentEvents).toHaveBeenLastCalledWith(7, 1);
  });

  it('uses the guest token to load shipment events on guest order pages', async () => {
    const orders = { getShipmentEvents: vi.fn() };
    const cart = {
      getGuestShipmentEvents: vi.fn().mockReturnValue(of({ ...timeline, hasNext: false })),
    };
    await TestBed.configureTestingModule({
      imports: [ShipmentTrackingTimelineComponent],
      providers: [
        { provide: OrderService, useValue: orders },
        { provide: CartService, useValue: cart },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ShipmentTrackingTimelineComponent);
    fixture.componentRef.setInput('orderId', 12);
    fixture.componentRef.setInput('guestToken', 'guest-access-token');
    fixture.detectChanges();

    expect(cart.getGuestShipmentEvents).toHaveBeenCalledWith('guest-access-token', 0);
    expect(orders.getShipmentEvents).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Oakland, CA');
  });
});
