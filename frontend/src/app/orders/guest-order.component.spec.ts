import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderResponse, ReturnRequestResponse } from '../models/order.model';
import { AccountService } from '../services/account.service';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { PaymentService } from '../services/payment.service';
import { GuestOrderComponent } from './guest-order.component';

describe('GuestOrderComponent returns', () => {
  const order: OrderResponse = {
    id: 1, orderNumber: 'ORD-1', idempotencyKey: '', status: 'DELIVERED', paymentStatus: 'SUCCEEDED',
    currency: 'USD', subtotalAmount: 20, discountAmount: 0, shippingAmount: 0, shippingOptionCode: 'STANDARD',
    taxAmount: 0, taxRate: 0, couponCode: null, totalAmount: 20, createdAt: '2026-12-24T00:00:00Z',
    shippingAddress: null,
    items: [{ id: 3, productId: 4, skuSnapshot: 'SKU', productNameSnapshot: 'Gift',
      quantity: 2, unitPriceSnapshot: 10, lineTotal: 20, reviewSubmitted: false }],
    returnRequests: [],
  };
  const requested: ReturnRequestResponse = {
    id: 9, orderId: 1, status: 'REQUESTED', reason: 'Damaged', refundAmount: 10,
    items: [{ orderItemId: 3, productName: 'Gift', sku: 'SKU', quantity: 1 }],
    adminNote: null, returnCarrier: null, returnTrackingNumber: null, returnTrackingUrl: null,
    requestedAt: '2026-12-24T00:00:00Z', reviewedAt: null, receivedAt: null, completedAt: null,
  };

  async function setup(currentOrder: OrderResponse, orders: object) {
    await TestBed.configureTestingModule({
      imports: [GuestOrderComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({ token: 'guest-secret' })) } },
        { provide: CartService, useValue: { getGuestOrder: vi.fn().mockReturnValue(of({ order: currentOrder })) } },
        { provide: OrderService, useValue: orders },
        { provide: PaymentService, useValue: {} },
        { provide: AccountService, useValue: {} },
        { provide: AuthService, useValue: { isAuthenticated: () => false } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(GuestOrderComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('submits selected items and updates remaining quantities without a login', async () => {
    const orders = { requestGuestReturn: vi.fn().mockReturnValue(of(requested)) };
    const fixture = await setup(order, orders);
    const input: HTMLInputElement = fixture.nativeElement.querySelector('input[type=number]');
    input.value = '1';
    input.dispatchEvent(new Event('input'));
    const reason: HTMLTextAreaElement = fixture.nativeElement.querySelector('textarea');
    reason.value = ' Damaged ';
    reason.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const button: HTMLButtonElement = [...fixture.nativeElement.querySelectorAll('button')]
      .find((candidate: HTMLButtonElement) => candidate.textContent?.includes('Request selected items'));
    expect(button.disabled).toBe(false);
    button.click();
    fixture.detectChanges();

    expect(orders.requestGuestReturn).toHaveBeenCalledWith(
      'guest-secret', 'Damaged', [{ orderItemId: 3, quantity: 1 }],
    );
    expect(fixture.nativeElement.textContent).toContain('Return request submitted.');
    expect(fixture.nativeElement.textContent).toContain('REQUESTED');
    expect(fixture.nativeElement.querySelector('input[type=number]').max).toBe('1');
    expect(reason.value).toBe('');
  });

  it('does not offer payment again after a partial refund', async () => {
    const fixture = await setup({ ...order, paymentStatus: 'PARTIALLY_REFUNDED' }, {});
    expect(fixture.nativeElement.textContent).not.toContain('Pay now');
  });

  it('submits approved tracking and surfaces server errors', async () => {
    const approved: ReturnRequestResponse = { ...requested, status: 'APPROVED' };
    const orders = {
      submitGuestReturnTracking: vi.fn()
        .mockReturnValueOnce(throwError(() => ({ error: { message: 'Tracking rejected' } })))
        .mockReturnValueOnce(of({ ...approved, status: 'IN_TRANSIT', returnCarrier: 'UPS',
          returnTrackingNumber: '123' })),
    };
    const fixture = await setup({ ...order, returnRequests: [approved] }, orders);
    const carrier: HTMLInputElement = fixture.nativeElement.querySelector('input[maxlength="80"]');
    const tracking: HTMLInputElement = fixture.nativeElement.querySelector('input[maxlength="120"]');
    carrier.value = ' UPS ';
    carrier.dispatchEvent(new Event('input'));
    tracking.value = ' 123 ';
    tracking.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const button: HTMLButtonElement = [...fixture.nativeElement.querySelectorAll('button')]
      .find((candidate: HTMLButtonElement) => candidate.textContent?.includes('Submit return tracking'));
    expect(button.disabled).toBe(false);
    button.click();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Tracking rejected');
    button.click();
    fixture.detectChanges();
    expect(orders.submitGuestReturnTracking).toHaveBeenCalledWith('guest-secret', 9, 'UPS', '123');
    expect(fixture.nativeElement.textContent).toContain('IN_TRANSIT');
    expect(fixture.nativeElement.textContent).toContain('Return tracking submitted.');
  });
});
