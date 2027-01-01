import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { PurchaseInvoice, PurchaseOrder } from '../models/purchase-order.model';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { PurchaseOrderInvoicesComponent } from './purchase-order-invoices.component';

describe('PurchaseOrderInvoicesComponent', () => {
  const order: PurchaseOrder = {
    id: 42, supplier: 'Supplier', supplierId: null, status: 'CANCELLED', createdBy: 'admin@example.com',
    createdAt: '2026-01-01T00:00:00Z', cancelledBy: null, cancelledAt: null, expectedArrivalDate: null,
    overdue: false, nextFollowUpDate: null, followUpDue: false, costCurrency: 'USD', estimatedTotal: '20.00',
    lines: [{ id: 13, productId: 8, sku: 'CHAIR', productName: 'Chair', size: null, color: null,
      orderedQuantity: 2, receivedQuantity: 1, unitCost: '10.00', estimatedLineTotal: '20.00' }],
  };
  const invoice: PurchaseInvoice = {
    id: 1, orderId: 42, invoiceNumber: 'INV-1', invoiceDate: '2026-01-02', currency: 'USD',
    subtotal: '25.00', recordedBy: 'admin@example.com', recordedAt: '2026-01-02T00:00:00Z',
    voidedAt: null, voidedBy: null, voidReason: null,
    lines: [{ orderLineId: 13, sku: 'CHAIR', productName: 'Chair', size: null, color: null,
      quantity: 2, unitCost: '12.50', lineSubtotal: '25.00', estimatedUnitCost: '10.00', comparison: 'ABOVE' }],
  };

  beforeEach(() => sessionStorage.clear());
  afterEach(() => sessionStorage.clear());

  async function setup() {
    const orders = {
      invoices: vi.fn((_id: number, page: number) => of({
        items: [invoice], page, size: 20, totalElements: 1, totalPages: 1,
      })),
      invoiceReconciliation: vi.fn(() => of([{
        orderLineId: 13, sku: 'CHAIR', orderedQuantity: 2, receivedQuantity: 1, invoicedQuantity: '2',
        uninvoicedReceivedQuantity: '0', exceedsReceived: true, exceedsOrdered: false,
      }])),
      recordInvoice: vi.fn(() => of(invoice)),
      voidInvoice: vi.fn(() => of(invoice)),
    };
    await TestBed.configureTestingModule({
      imports: [PurchaseOrderInvoicesComponent], providers: [{ provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(PurchaseOrderInvoicesComponent);
    fixture.componentRef.setInput('order', order);
    fixture.detectChanges();
    return { fixture, orders };
  }

  it('shows discrepancies and records exact invoice costs on a cancelled order', async () => {
    const { fixture, orders } = await setup();
    const component = fixture.componentInstance;
    expect(fixture.nativeElement.textContent).toContain('More invoiced than received');
    expect(fixture.nativeElement.textContent).toContain('Above estimate');
    component.updateLine(13, 'quantity', '2');
    component.updateLine(13, 'unitCost', '12.50');
    expect(component.draftSubtotal()).toBe('25.00');
    component.record(' INV-1 ', '2026-01-02', 'usd', true);
    expect(orders.recordInvoice).toHaveBeenCalledWith(42, {
      requestKey: expect.any(String), invoiceNumber: 'INV-1', invoiceDate: '2026-01-02', currency: 'USD',
      lines: [{ orderLineId: 13, quantity: 2, unitCost: '12.50' }],
    });
    expect(sessionStorage.getItem('purchase-order-invoice-pending-42')).toBeNull();
    expect(component.message()).toBe('Invoice recorded.');
  });

  it('refreshes reconciliation when received quantities change without discarding the invoice draft', async () => {
    const { fixture, orders } = await setup();
    fixture.componentInstance.updateLine(13, 'quantity', '1');
    fixture.componentRef.setInput('order', { ...order, lines: [{ ...order.lines[0], receivedQuantity: 0 }] });
    fixture.detectChanges();
    expect(orders.invoiceReconciliation).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.draftValue(13).quantity).toBe('1');
  });

  it('retains the exact request after an uncertain result and restores it after component recreation', async () => {
    const { fixture, orders } = await setup();
    orders.recordInvoice.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    const component = fixture.componentInstance;
    component.updateLine(13, 'quantity', '1');
    component.updateLine(13, 'unitCost', '0.01');
    component.record('INV-2', '2026-01-02', 'USD', true);
    const saved = component.pending();
    expect(saved).not.toBeNull();
    fixture.destroy();
    const replacement = TestBed.createComponent(PurchaseOrderInvoicesComponent);
    replacement.componentRef.setInput('order', order);
    replacement.detectChanges();
    expect(replacement.componentInstance.pending()).toEqual(saved);
    replacement.componentInstance.retry();
    expect(orders.recordInvoice).toHaveBeenLastCalledWith(42, saved);
    expect(replacement.componentInstance.pending()).toBeNull();
    expect(sessionStorage.getItem('purchase-order-invoice-pending-42')).toBeNull();
  });

  it('retains an in-flight request if the order detail is destroyed before the response', async () => {
    const { fixture, orders } = await setup();
    const response = new Subject<PurchaseInvoice>();
    orders.recordInvoice.mockReturnValueOnce(response);
    fixture.componentInstance.updateLine(13, 'quantity', '1');
    fixture.componentInstance.updateLine(13, 'unitCost', '1.00');
    fixture.componentInstance.record('INV-3', '2026-01-02', 'USD', true);
    const saved = fixture.componentInstance.pending();
    fixture.destroy();
    const replacement = TestBed.createComponent(PurchaseOrderInvoicesComponent);
    replacement.componentRef.setInput('order', order);
    replacement.detectChanges();
    expect(replacement.componentInstance.pending()).toEqual(saved);
  });

  it('rejects invalid quantities and requires a reason to void', async () => {
    const { fixture, orders } = await setup();
    const component = fixture.componentInstance;
    component.updateLine(13, 'quantity', '1.5');
    component.updateLine(13, 'unitCost', '1.00');
    component.record('INV', '2026-01-02', 'USD', true);
    expect(orders.recordInvoice).not.toHaveBeenCalled();
    component.startVoid(invoice);
    component.voidInvoice(invoice);
    expect(orders.voidInvoice).not.toHaveBeenCalled();
    component.voidReason.set('Correction');
    component.voidInvoice(invoice);
    expect(orders.voidInvoice).toHaveBeenCalledWith(42, 1, 'Correction');
    expect(component.message()).toContain('history is retained');
  });

  it('blocks new invoices when a saved request is corrupted until explicitly discarded', async () => {
    sessionStorage.setItem('purchase-order-invoice-pending-42', '{invalid');
    const { fixture, orders } = await setup();
    const component = fixture.componentInstance;
    expect(component.storageProblem()).toContain('Could not read');
    component.record('INV', '2026-01-02', 'USD', true);
    expect(orders.recordInvoice).not.toHaveBeenCalled();
    component.discardPending();
    expect(component.storageProblem()).toBeNull();
  });

  it('explains an invoice-number conflict without discarding the saved request', async () => {
    const { fixture, orders } = await setup();
    orders.recordInvoice.mockReturnValueOnce(throwError(() => ({ status: 409 })));
    const component = fixture.componentInstance;
    component.updateLine(13, 'quantity', '1');
    component.updateLine(13, 'unitCost', '1.00');
    component.record('INV', '2026-01-02', 'USD', true);
    expect(component.error()).toContain('number may already be active');
    expect(component.pending()).not.toBeNull();
  });
});
