import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import {
  AdminFulfillmentService, FulfillmentOrder, FulfillmentQueue,
} from '../services/admin-fulfillment.service';
import { OrderService } from '../services/order.service';
import { AdminFulfillmentComponent } from './admin-fulfillment.component';

describe('AdminFulfillmentComponent', () => {
  const order: FulfillmentOrder = {
    id: 1, orderNumber: 'ORD-1', createdAt: '2026-12-24T00:00:00Z', shippingOptionCode: 'STANDARD',
    items: [{ id: 2, sku: 'SKU-2', productName: 'Shirt', variantSize: 'L', variantColor: 'Blue',
      quantity: 2, packed: false }],
  };
  const page: FulfillmentQueue = { orders: [order], page: 0, size: 20, totalElements: 1, totalPages: 1 };
  const empty: FulfillmentQueue = { orders: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };

  async function setup(fulfillment: object, orders: object = {}) {
    await TestBed.configureTestingModule({
      imports: [AdminFulfillmentComponent],
      providers: [
        provideRouter([]),
        { provide: AdminFulfillmentService, useValue: fulfillment },
        { provide: OrderService, useValue: orders },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminFulfillmentComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('displays and prints SKU snapshots and saves checklist changes', async () => {
    const response = new Subject<FulfillmentOrder>();
    const fulfillment = {
      list: vi.fn().mockReturnValue(of(page)),
      updateItem: vi.fn().mockReturnValue(response),
    };
    const fixture = await setup(fulfillment);
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('ORD-1');
    expect(text).toContain('Shirt (SKU-2)');
    expect(text).toContain('Size: L');
    expect(text).toContain('Color: Blue');
    expect(text).toContain('× 2');
    const checkbox: HTMLInputElement = fixture.nativeElement.querySelector('input[type=checkbox]');
    checkbox.click();
    fixture.detectChanges();
    expect(fulfillment.updateItem).toHaveBeenCalledWith(1, order.items[0], true);
    expect(checkbox.disabled).toBe(true);
    response.next({ ...order, items: [{ ...order.items[0], packed: true }] });
    response.complete();
    fixture.detectChanges();
    expect(checkbox.checked).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('1 of 1 lines packed');
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    fixture.componentInstance.print();
    expect(print).toHaveBeenCalledOnce();
    print.mockRestore();
  });

  it('refreshes after a stale checklist update and reports the conflict', async () => {
    const current = { ...order, items: [{ ...order.items[0], packed: true }] };
    const fulfillment = {
      list: vi.fn().mockReturnValueOnce(of(page)).mockReturnValueOnce(of({ ...page, orders: [current] })),
      updateItem: vi.fn().mockReturnValue(throwError(() => ({
        status: 409, error: { message: 'Packing checklist changed. Refresh and try again.' },
      }))),
    };
    const fixture = await setup(fulfillment);
    const checkbox: HTMLInputElement = fixture.nativeElement.querySelector('input[type=checkbox]');
    checkbox.click();
    fixture.detectChanges();
    expect(fulfillment.list).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.textContent).toContain('Packing checklist changed');
    expect(fixture.nativeElement.querySelector('input[type=checkbox]').checked).toBe(true);
  });

  it('uses the existing shipping action and reloads the queue', async () => {
    const fulfillment = { list: vi.fn().mockReturnValueOnce(of(page)).mockReturnValueOnce(of(empty)) };
    const orders = { updateOrderStatus: vi.fn().mockReturnValue(of({})) };
    const fixture = await setup(fulfillment, orders);
    fixture.componentInstance.ship(order, ' UPS ', ' 123 ');
    fixture.detectChanges();
    expect(orders.updateOrderStatus).toHaveBeenCalledWith(1, 'SHIPPED', 'UPS', '123');
    expect(fixture.nativeElement.textContent).toContain('Order ORD-1 marked shipped.');
    expect(fixture.nativeElement.textContent).toContain('No paid, confirmed orders');
  });

  it('shows a retry when the queue cannot be loaded', async () => {
    const fulfillment = { list: vi.fn().mockReturnValue(throwError(() => new Error('offline'))) };
    const fixture = await setup(fulfillment);
    expect(fixture.nativeElement.textContent).toContain('Could not load the fulfillment queue.');
    expect(fixture.nativeElement.textContent).toContain('Retry');
  });
});
