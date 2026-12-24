import { convertToParamMap } from '@angular/router';
import { of, Subject } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { OrderResponse } from '../models/order.model';
import { AccountService } from '../services/account.service';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { OrderTrackingComponent } from './order-tracking.component';

describe('OrderTrackingComponent', () => {
  const order: OrderResponse = {
    id: 4,
    orderNumber: 'ORD-104',
    idempotencyKey: '',
    status: 'SHIPPED',
    currency: 'USD',
    subtotalAmount: 20,
    discountAmount: 0,
    shippingAmount: 0,
    shippingOptionCode: 'STANDARD',
    taxAmount: 0,
    taxRate: 0,
    couponCode: null,
    totalAmount: 20,
    createdAt: '2026-12-24T00:00:00Z',
    carrier: 'UPS',
    trackingNumber: '1Z123',
    trackingUrl: 'https://carrier.example/track/1Z123',
    estimatedDeliveryAt: '2026-12-26T00:00:00Z',
    items: [],
    shippingAddress: null,
  };
  const preferences = {
    outForDeliveryEmails: true,
    deliveryExceptionEmails: false,
    deliveryExceptionResolutionEmails: true,
    estimatedDeliveryEmails: false,
  };
  const timeline = {
    events: [{
      id: 1, status: 'DELIVERY_EXCEPTION', occurredAt: '2026-12-24T00:00:00Z', location: null,
    }],
    page: 0,
    hasNext: false,
  };

  it('searches only signed-in orders and shows shipment email preferences', async () => {
    const orders = {
      searchOrders: vi.fn().mockReturnValue(of({
        orders: [order], page: 0, size: 20, totalElements: 1, totalPages: 1,
      })),
      getShipmentEvents: vi.fn().mockReturnValue(of(timeline)),
    };
    const account = { getShipmentNotificationPreferences: vi.fn().mockReturnValue(of(preferences)) };
    const queryParamMap = new Subject<ReturnType<typeof convertToParamMap>>();
    await TestBed.configureTestingModule({
      imports: [OrderTrackingComponent],
      providers: [
        { provide: OrderService, useValue: orders },
        { provide: AccountService, useValue: account },
        { provide: CartService, useValue: { getGuestOrder: vi.fn() } },
        { provide: ActivatedRoute, useValue: { queryParamMap } },
        { provide: Router, useValue: { navigate: vi.fn() } },
        { provide: AuthService, useValue: { isAuthenticated: () => true } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(OrderTrackingComponent);
    fixture.detectChanges();
    fixture.componentInstance.orderNumber = 'ORD-104';
    fixture.componentInstance.searchOrder();
    fixture.detectChanges();

    expect(orders.searchOrders).toHaveBeenCalledWith({
      q: 'ORD-104', status: '', paymentStatus: '', from: '', to: '',
    }, 0);
    expect(account.getShipmentNotificationPreferences).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Estimated delivery changes: Off');
    expect(fixture.nativeElement.textContent).toContain('Open carrier tracking');
    expect(fixture.nativeElement.textContent).toContain('reported a delivery exception');
  });

  it('loads a guest order from its access token and removes it from the route', async () => {
    const queryParamMap = new Subject<ReturnType<typeof convertToParamMap>>();
    const cart = {
      getGuestOrder: vi.fn().mockReturnValue(of({ order })),
      getGuestShipmentEvents: vi.fn().mockReturnValue(of(timeline)),
    };
    const router = { navigate: vi.fn().mockResolvedValue(true) };
    await TestBed.configureTestingModule({
      imports: [OrderTrackingComponent],
      providers: [
        { provide: OrderService, useValue: { searchOrders: vi.fn() } },
        { provide: AccountService, useValue: { getShipmentNotificationPreferences: vi.fn() } },
        { provide: CartService, useValue: cart },
        { provide: ActivatedRoute, useValue: { queryParamMap } },
        { provide: Router, useValue: router },
        { provide: AuthService, useValue: { isAuthenticated: () => false } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(OrderTrackingComponent);
    fixture.detectChanges();
    queryParamMap.next(convertToParamMap({ token: 'guest-secret' }));
    fixture.detectChanges();

    expect(cart.getGuestOrder).toHaveBeenCalledWith('guest-secret');
    expect(router.navigate).toHaveBeenCalledWith([], expect.objectContaining({
      queryParams: { token: null },
      replaceUrl: true,
    }));
    expect(fixture.nativeElement.textContent).toContain('Order ORD-104');
    expect(fixture.nativeElement.textContent).toContain('Guest order email updates');
  });
});
