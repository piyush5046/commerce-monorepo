import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { InventoryItem } from '../models/product.model';
import { PurchaseOrder, PurchaseOrderFollowUp, PurchaseOrderListFilter, PurchasePage, PurchaseReceipt } from '../models/purchase-order.model';
import { ProductService } from '../services/product.service';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { SupplierService } from '../services/supplier.service';
import { AdminPurchaseOrdersComponent } from './admin-purchase-orders.component';

describe('AdminPurchaseOrdersComponent', () => {
  const sku: InventoryItem = {
    id: 8, productId: 7, name: 'Chair', sku: 'CHAIR-BLUE', size: 'M', color: 'Blue',
    stockQuantity: 0, reorderPoint: 2, replenishmentTarget: 10,
    incomingQuantity: '2', suggestedOrderQuantity: 8, preferredSupplier: null,
  };
  const order: PurchaseOrder = {
    id: 42, supplier: 'Supplier', supplierId: null, status: 'OPEN', createdBy: 'admin@example.com',
    createdAt: '2026-01-01T00:00:00Z', cancelledBy: null, cancelledAt: null,
    expectedArrivalDate: '2000-01-01', overdue: true, nextFollowUpDate: null, followUpDue: false,
    costCurrency: null, estimatedTotal: null,
    lines: [{ id: 13, productId: 8, sku: sku.sku, productName: 'Chair', size: 'M', color: 'Blue',
      orderedQuantity: 5, receivedQuantity: 0, unitCost: null, estimatedLineTotal: null }],
  };
  const emptyHistory: PurchasePage<PurchaseReceipt> = {
    items: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
  };
  const followUp: PurchaseOrderFollowUp = {
    id: 1, note: 'Called supplier', recordedBy: 'admin@example.com', recordedAt: '2026-01-02T10:00:00Z',
  };

  async function setup(options: { query?: Record<string, string>; failFirstReceipt?: boolean; conflict?: boolean } = {}) {
    const inventory = { getInventory: vi.fn(() => of({
      items: [sku], page: 0, size: 20, totalElements: 1, totalPages: 1,
    })) };
    const suppliers = { list: vi.fn(() => of({
      items: [{ id: 7, name: 'Directory supplier', contactName: 'Alex', email: null, phone: null, active: true, revision: 0 }],
      page: 0, size: 20, totalElements: 1, totalPages: 1,
    })) };
    const purchaseOrders = {
      list: vi.fn((page: number, _status: PurchaseOrderListFilter) =>
        of({ items: [order], page, size: 20, totalElements: 1, totalPages: 1 })),
      get: vi.fn(() => of(order)),
      receipts: vi.fn(() => of(emptyHistory)),
      invoices: vi.fn(() => of({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
      invoiceReconciliation: vi.fn(() => of([])),
      followUps: vi.fn((_id: number, page: number) => of({
        items: [followUp], page, size: 20, totalElements: 1, totalPages: 1,
      })),
      addFollowUp: vi.fn(() => of(followUp)),
      create: vi.fn(() => of(order)),
      costSuggestion: vi.fn(() => of({ suggestion: {
        orderId: 31, createdAt: '2026-01-01T00:00:00Z', currency: 'USD', unitCost: '0.00', status: 'OPEN',
      } })),
      updateArrival: vi.fn(() => of({ ...order, expectedArrivalDate: '2099-01-01', overdue: false })),
      updateFollowUpReminder: vi.fn(() => of<PurchaseOrder>({ ...order, nextFollowUpDate: '2099-01-01' })),
      incoming: vi.fn(() => of({
        items: [{ id: 42, supplier: 'Supplier', status: 'OPEN', expectedArrivalDate: '2000-01-01',
          overdue: true, remainingQuantity: 2 }],
        page: 0, size: 20, totalElements: 1, totalPages: 1,
      })),
      cancel: vi.fn(() => of({ ...order, status: 'CANCELLED' })),
      receive: vi.fn(),
      reverseReceipt: vi.fn(),
    };
    const receipt: PurchaseReceipt = {
      id: 1, lineId: 13, sku: sku.sku, quantity: 2, expectedReceived: 0,
      receivedBy: 'admin@example.com', receivedAt: '2026-01-01T00:00:00Z',
      reversedBy: null, reversedAt: null, reversalReason: null,
    };
    if (options.conflict) purchaseOrders.receive.mockReturnValue(throwError(() => ({ status: 409 })));
    else if (options.failFirstReceipt) purchaseOrders.receive
      .mockReturnValueOnce(throwError(() => ({ status: 408 }))).mockReturnValue(of(receipt));
    else purchaseOrders.receive.mockReturnValue(of(receipt));
    await TestBed.configureTestingModule({
      imports: [AdminPurchaseOrdersComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(options.query ?? {}) } } },
        { provide: ProductService, useValue: inventory },
        { provide: PurchaseOrderService, useValue: purchaseOrders },
        { provide: SupplierService, useValue: suppliers },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminPurchaseOrdersComponent);
    fixture.detectChanges();
    return { fixture, inventory, purchaseOrders, suppliers };
  }

  it('retries an unconfirmed full reversal with the original reason', async () => {
    const { fixture, purchaseOrders } = await setup();
    const receipt: PurchaseReceipt = {
      id: 11, lineId: 13, sku: sku.sku, quantity: 2, expectedReceived: 0,
      receivedBy: 'admin@example.com', receivedAt: '2026-01-01T00:00:00Z',
      reversedBy: null, reversedAt: null, reversalReason: null,
    };
    purchaseOrders.receipts.mockReturnValue(of({ ...emptyHistory, items: [receipt], totalElements: 1, totalPages: 1 }));
    purchaseOrders.reverseReceipt.mockReturnValueOnce(throwError(() => ({ status: 503 })))
      .mockReturnValueOnce(of({ ...receipt, reversedAt: '2026-01-02T00:00:00Z',
        reversedBy: 'admin@example.com', reversalReason: 'Incorrect count' }));
    fixture.componentInstance.open(order.id);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (label: string) => Array.from(element.querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === label)!;
    button('Reverse receipt #11').click();
    fixture.detectChanges();
    const input = element.querySelector<HTMLInputElement>('input[maxlength="500"]')!;
    input.value = 'Incorrect count';
    input.dispatchEvent(new Event('input'));
    button('Confirm full reversal').click();
    fixture.detectChanges();
    expect(purchaseOrders.reverseReceipt).toHaveBeenCalledWith(42, 11, 'Incorrect count');
    expect(input.disabled).toBe(true);
    expect(element.textContent).toContain('Outcome unconfirmed');
    button('Confirm full reversal').click();
    expect(purchaseOrders.reverseReceipt).toHaveBeenCalledTimes(2);
    expect(purchaseOrders.reverseReceipt).toHaveBeenLastCalledWith(42, 11, 'Incorrect count');
    expect(fixture.componentInstance.reversalUnconfirmed()).toBe(false);
    expect(fixture.componentInstance.message()).toBe('Receipt reversed.');
  });

  it('confirms an uncertain reversal from receipt history', async () => {
    const { fixture, purchaseOrders } = await setup();
    const receipt: PurchaseReceipt = {
      id: 11, lineId: 13, sku: sku.sku, quantity: 2, expectedReceived: 0,
      receivedBy: 'admin@example.com', receivedAt: '2026-01-01T00:00:00Z',
      reversedBy: null, reversedAt: null, reversalReason: null,
    };
    const history = { ...emptyHistory, items: [receipt], totalElements: 1, totalPages: 1 };
    purchaseOrders.receipts.mockReturnValue(of(history));
    purchaseOrders.reverseReceipt.mockReturnValue(throwError(() => ({ status: 503 })));
    const component = fixture.componentInstance;
    component.open(order.id);
    component.startReversal(receipt.id);
    component.reversalReason.set('Correction');
    component.reverseReceipt(order.id, receipt.id);
    expect(component.reversalUnconfirmed()).toBe(true);
    purchaseOrders.receipts.mockReturnValue(of({ ...history, items: [{ ...receipt,
      reversedAt: '2026-01-02T00:00:00Z', reversedBy: 'admin@example.com', reversalReason: 'Correction' }] }));
    component.refreshDetail();
    fixture.detectChanges();
    expect(component.reversalUnconfirmed()).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Reversed by admin@example.com');
    expect(fixture.nativeElement.textContent).toContain('Correction');
  });

  it('reports when a retried receipt has already been reversed', async () => {
    const { fixture, purchaseOrders } = await setup();
    purchaseOrders.receive.mockReturnValueOnce(of({
      id: 11, lineId: 13, sku: sku.sku, quantity: 2, expectedReceived: 0,
      receivedBy: 'admin@example.com', receivedAt: '2026-01-01T00:00:00Z',
      reversedBy: 'admin@example.com', reversedAt: '2026-01-02T00:00:00Z', reversalReason: 'Correction',
    }));
    fixture.componentInstance.receive(order, order.lines[0], 2);
    expect(fixture.componentInstance.message()).toContain('subsequently reversed');
  });

  it('starts from an inventory SKU and creates a multi-step purchase order', async () => {
    const { fixture, inventory, purchaseOrders } = await setup({ query: { sku: 'CHAIR-BLUE' } });
    expect(inventory.getInventory).toHaveBeenCalledWith('all', 5, 'CHAIR-BLUE', 0);
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('2 incoming');
    expect(element.querySelector<HTMLInputElement>('td input')!.value).toBe('8');
    fixture.componentInstance.addLine(sku, 1.5);
    expect(fixture.componentInstance.error()).toContain('whole quantity');
    fixture.componentInstance.addLine(sku, 4);
    fixture.componentInstance.addLine(sku, 2);
    expect(fixture.componentInstance.error()).toContain('already selected');
    fixture.componentInstance.create('  Supplier  ', '2099-01-01', true);
    expect(purchaseOrders.create).toHaveBeenCalledWith('Supplier', [{ productId: 8, quantity: 4, unitCost: null }], '2099-01-01', undefined, null);
    expect(fixture.componentInstance.detail()?.id).toBe(42);
    expect(fixture.componentInstance.draft()).toEqual([]);
    expect(inventory.getInventory).toHaveBeenCalledTimes(2);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('It has not been sent to the supplier');
  });

  it('validates and submits an exact cost estimate', async () => {
    const { fixture, purchaseOrders } = await setup();
    const component = fixture.componentInstance;
    component.addLine(sku, 3);
    component.setUnitCost(sku.id, '12.50');
    component.create('Supplier', '', true);
    expect(purchaseOrders.create).not.toHaveBeenCalled();
    component.costCurrency.set('usd');
    expect(component.estimate(component.draft())).toBe('37.50');
    component.create('Supplier', '', true);
    expect(purchaseOrders.create).toHaveBeenCalledWith('Supplier',
      [{ productId: sku.id, quantity: 3, unitCost: '12.50' }], null, undefined, 'USD');
  });

  it('lets an admin explicitly apply a historical supplier cost to an order', async () => {
    const { fixture, purchaseOrders } = await setup();
    const component = fixture.componentInstance;
    component.addLine(sku, 3);
    component.selectedSupplier.set({ id: 7, name: 'Directory supplier' });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (text: string) => Array.from(element.querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === text)!;
    button('Check previous cost for CHAIR-BLUE').click();
    fixture.detectChanges();
    expect(purchaseOrders.costSuggestion).toHaveBeenCalledWith(7, 8);
    expect(element.textContent).toContain('historical estimate');
    expect(component.draft()[0].unitCost).toBe('');
    button('Use previous cost for CHAIR-BLUE').click();
    fixture.detectChanges();
    expect(component.costCurrency()).toBe('USD');
    expect(component.draft()[0].unitCost).toBe('0.00');
    component.create('', '', true);
    expect(purchaseOrders.create).toHaveBeenCalledWith(null,
      [{ productId: 8, quantity: 3, unitCost: '0.00' }], null, 7, 'USD');
  });

  it('selects a directory supplier and submits its ID instead of free text', async () => {
    const { fixture, purchaseOrders, suppliers } = await setup();
    const component = fixture.componentInstance;
    component.addLine(sku, 2);
    const button = (label: string) => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(element => element.textContent?.trim() === label)!;
    button('Choose from supplier directory').click();
    fixture.detectChanges();
    expect(suppliers.list).toHaveBeenCalledWith('', 0, 'active');
    button('Select supplier #7').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Directory supplier: Directory supplier');
    component.create('', '', true);
    expect(purchaseOrders.create).toHaveBeenCalledWith(null, [{ productId: 8, quantity: 2, unitCost: null }], null, 7, null);
    expect(component.selectedSupplier()).toBeNull();
  });

  it('offers active per-SKU suggestions without replacing an explicit supplier', async () => {
    const { fixture, purchaseOrders } = await setup();
    const component = fixture.componentInstance;
    component.addLine({ ...sku, preferredSupplier: { id: 4, name: 'Preferred', active: true } }, 2);
    component.addLine({ ...sku, id: 9, sku: 'OTHER', preferredSupplier: { id: 5, name: 'Archived', active: false } }, 1);
    component.selectedSupplier.set({ id: 7, name: 'Already chosen' });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Preferred supplier for CHAIR-BLUE: Preferred');
    expect(element.textContent?.replace(/\s+/g, ' ')).toContain('Archived (archived; unavailable for new orders)');
    expect(component.selectedSupplier()?.id).toBe(7);
    const buttons = Array.from(element.querySelectorAll('button')).filter(button => button.textContent?.trim() === 'Use this supplier');
    expect(buttons).toHaveLength(1);
    buttons[0].click();
    expect(component.selectedSupplier()?.id).toBe(4);
    component.create('', '', true);
    expect(purchaseOrders.create).toHaveBeenCalledWith(null, [{ productId: 8, quantity: 2, unitCost: null }, { productId: 9, quantity: 1, unitCost: null }], null, 4, null);
  });

  it('retains the selected supplier and draft if it was archived before creation', async () => {
    const { fixture, purchaseOrders } = await setup();
    fixture.componentInstance.addLine(sku, 2);
    fixture.componentInstance.selectedSupplier.set({
      id: 7, name: 'Directory supplier',
    });
    purchaseOrders.create.mockReturnValueOnce(throwError(() => ({ status: 409 })));
    fixture.componentInstance.create('', '', true);
    expect(fixture.componentInstance.error()).toContain('archived');
    expect(fixture.componentInstance.draft()).toHaveLength(1);
    expect(fixture.componentInstance.selectedSupplier()?.id).toBe(7);
  });

  it('links a historical order to its supplier record', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    purchaseOrders.get.mockReturnValueOnce(of({ ...order, supplierId: 7 }));
    fixture.componentInstance.refreshDetail();
    fixture.detectChanges();
    const link = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('a'))
      .find(element => element.textContent?.includes('View supplier record'))!;
    expect(link.getAttribute('href')).toBe('/admin/suppliers?supplierId=7');
  });

  it('retries an uncertain receipt with the same idempotency key and payload', async () => {
    const { fixture, inventory, purchaseOrders } = await setup({ query: { orderId: '42' }, failFirstReceipt: true });
    fixture.componentInstance.receive(order, order.lines[0], 2);
    expect(fixture.componentInstance.pending()).not.toBeNull();
    expect(fixture.componentInstance.error()).toContain('Could not confirm');
    fixture.componentInstance.retryReceipt();
    expect(purchaseOrders.receive).toHaveBeenCalledTimes(2);
    expect(purchaseOrders.receive.mock.calls[0]).toEqual(purchaseOrders.receive.mock.calls[1]);
    expect(fixture.componentInstance.pending()).toBeNull();
    expect(fixture.componentInstance.message()).toContain('Receipt recorded');
    expect(purchaseOrders.get).toHaveBeenCalledTimes(2);
    expect(inventory.getInventory).toHaveBeenCalledTimes(2);
  });

  it('rejects invalid quantities and reloads after a stale receipt conflict', async () => {
    const { fixture, inventory, purchaseOrders } = await setup({ query: { orderId: '42' }, conflict: true });
    fixture.componentInstance.receive(order, order.lines[0], 6);
    expect(purchaseOrders.receive).not.toHaveBeenCalled();
    fixture.componentInstance.receive(order, order.lines[0], 1);
    expect(fixture.componentInstance.pending()).toBeNull();
    expect(fixture.componentInstance.error()).toContain('rejected');
    expect(purchaseOrders.get).toHaveBeenCalledTimes(2);
    fixture.componentInstance.cancel(42);
    expect(purchaseOrders.cancel).toHaveBeenCalledWith(42);
    expect(inventory.getInventory).toHaveBeenCalledTimes(2);
  });

  it('requires an explicit quantity when existing stock and incoming orders cover the target', async () => {
    const { fixture, inventory } = await setup();
    inventory.getInventory.mockReturnValue(of({
      items: [{ ...sku, suggestedOrderQuantity: 0 }], page: 0, size: 20, totalElements: 1, totalPages: 1,
    }));
    fixture.componentInstance.loadInventory();
    fixture.detectChanges();
    const input = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('td input')!;
    expect(input.value).toBe('');
    fixture.componentInstance.addLine(sku, input.valueAsNumber);
    expect(fixture.componentInstance.draft()).toEqual([]);
  });

  it('shows incoming dates for a selected SKU and updates an arrival using its expected value', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { sku: 'CHAIR-BLUE', incomingProductId: '8', orderId: '42' } });
    expect(purchaseOrders.incoming).toHaveBeenCalledWith(8, 0);
    expect(fixture.nativeElement.textContent).toContain('Incoming orders for CHAIR-BLUE');
    expect(fixture.nativeElement.textContent).toContain('2000-01-01');
    expect(fixture.nativeElement.textContent).toContain('Overdue');
    fixture.componentInstance.updateArrival(order, '2099-01-01', true);
    expect(purchaseOrders.updateArrival).toHaveBeenCalledWith(42, '2000-01-01', '2099-01-01');
    expect(purchaseOrders.incoming).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.detail()?.expectedArrivalDate).toBe('2099-01-01');
  });

  it('reports a stale arrival date without overwriting it', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    purchaseOrders.updateArrival.mockReturnValue(throwError(() => ({ status: 409 })));
    fixture.componentInstance.updateArrival(order, null, true);
    expect(purchaseOrders.updateArrival).toHaveBeenCalledWith(42, '2000-01-01', null);
    expect(fixture.componentInstance.error()).toContain('Refresh');
  });

  it('does not clear an arrival date when the save input is empty or invalid', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    fixture.componentInstance.updateArrival(order, '', true);
    fixture.componentInstance.updateArrival(order, '2099-01-01', false);
    expect(purchaseOrders.updateArrival).not.toHaveBeenCalled();
    expect(fixture.componentInstance.error()).toContain('arrival date');
  });

  it('switches to the overdue queue and preserves its filter after actions', async () => {
    const { fixture, purchaseOrders } = await setup();
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'all');
    const buttons = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'));
    buttons.find(button => button.textContent?.trim() === 'Overdue queue')!.click();
    fixture.detectChanges();
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'overdue');
    expect(fixture.nativeElement.textContent).toContain('oldest expected arrival first');
    expect(buttons.find(button => button.textContent?.trim() === 'Overdue queue')!.getAttribute('aria-pressed')).toBe('true');
    fixture.componentInstance.open(order.id);
    fixture.componentInstance.updateArrival(order, '2099-01-01', true);
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'overdue');
    fixture.componentInstance.receive(order, order.lines[0], 1);
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'overdue');
    fixture.componentInstance.cancel(order.id);
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'overdue');
    fixture.componentInstance.selectListFilter('all');
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'all');
  });

  it('returns to the last available queue page after orders leave it', async () => {
    const { fixture, purchaseOrders } = await setup();
    fixture.componentInstance.selectListFilter('overdue');
    purchaseOrders.list
      .mockReturnValueOnce(of({ items: [], page: 1, size: 20, totalElements: 1, totalPages: 1 }))
      .mockReturnValueOnce(of({ items: [order], page: 0, size: 20, totalElements: 1, totalPages: 1 }));
    fixture.componentInstance.orderPage(1);
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'overdue');
    expect(fixture.componentInstance.orders()?.page).toBe(0);
  });

  it('explains when the overdue queue is empty', async () => {
    const { fixture, purchaseOrders } = await setup();
    purchaseOrders.list.mockReturnValue(of({
      items: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
    }));
    fixture.componentInstance.selectListFilter('overdue');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No overdue purchase orders.');
  });

  it('shows the follow-up queue and saves or clears a reminder without recording a note', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    const buttons = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'));
    buttons.find(button => button.textContent?.trim() === 'Follow-up queue')!.click();
    fixture.detectChanges();
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'follow-up-due');
    expect(fixture.nativeElement.textContent).toContain('due today or earlier');
    const date = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input[type=date]'))
      .find(input => input.parentElement?.textContent?.includes('Next follow-up date'))!;
    date.value = '2099-01-01';
    const save = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Save follow-up date')!;
    save.click();
    expect(purchaseOrders.updateFollowUpReminder).toHaveBeenCalledWith(42, null, '2099-01-01');
    expect(purchaseOrders.list).toHaveBeenLastCalledWith(0, 'follow-up-due');
    expect(purchaseOrders.addFollowUp).not.toHaveBeenCalled();
    fixture.detectChanges();
    const clear = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Clear follow-up date')!;
    purchaseOrders.updateFollowUpReminder.mockReturnValueOnce(of(order));
    clear.click();
    expect(purchaseOrders.updateFollowUpReminder).toHaveBeenLastCalledWith(42, '2099-01-01', null);
  });

  it('rejects invalid reminder dates and reports stale or uncertain saves', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    fixture.componentInstance.updateFollowUpReminder(order, '', true);
    fixture.componentInstance.updateFollowUpReminder(order, '2099-01-01', false);
    expect(purchaseOrders.updateFollowUpReminder).not.toHaveBeenCalled();
    purchaseOrders.updateFollowUpReminder.mockReturnValueOnce(throwError(() => ({ status: 409 })));
    fixture.componentInstance.updateFollowUpReminder(order, '2099-01-01', true);
    expect(fixture.componentInstance.error()).toContain('changed. Refresh');
    purchaseOrders.updateFollowUpReminder.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    fixture.componentInstance.updateFollowUpReminder(order, '2099-01-01', true);
    expect(fixture.componentInstance.error()).toContain('Could not confirm');
  });

  it('shows an empty due queue and hides reminder controls for closed orders', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    purchaseOrders.list.mockReturnValueOnce(of({
      items: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
    }));
    fixture.componentInstance.selectListFilter('follow-up-due');
    purchaseOrders.get.mockReturnValueOnce(of({ ...order, status: 'CANCELLED', nextFollowUpDate: '2000-01-01' }));
    fixture.componentInstance.refreshDetail();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No follow-ups due.');
    expect(fixture.nativeElement.textContent).toContain('2000-01-01');
    expect(fixture.nativeElement.textContent).not.toContain('Save follow-up date');
    expect(fixture.nativeElement.textContent).not.toContain('Clear follow-up date');
  });

  it('records an internal follow-up and reloads the history', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    expect(purchaseOrders.followUps).toHaveBeenCalledWith(42, 0);
    expect(fixture.nativeElement.textContent).toContain('Called supplier');
    expect(fixture.nativeElement.textContent).toContain('admin@example.com');
    const textarea = (fixture.nativeElement as HTMLElement).querySelector('textarea')!;
    textarea.value = '  Called again\nWaiting for reply  ';
    textarea.dispatchEvent(new Event('input'));
    textarea.form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    expect(purchaseOrders.addFollowUp).toHaveBeenCalledWith(42, 'Called again\nWaiting for reply');
    expect(purchaseOrders.followUps).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.followUpDraft()).toBe('');
    expect(fixture.componentInstance.message()).toContain('Follow-up recorded');
  });

  it('validates notes and preserves the draft if a save cannot be confirmed', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    fixture.componentInstance.followUpDraft.set('   ');
    fixture.componentInstance.addFollowUp(order);
    fixture.componentInstance.followUpDraft.set('x'.repeat(2001));
    fixture.componentInstance.addFollowUp(order);
    expect(purchaseOrders.addFollowUp).not.toHaveBeenCalled();
    purchaseOrders.addFollowUp.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    fixture.componentInstance.followUpDraft.set('Waiting for supplier');
    fixture.componentInstance.addFollowUp(order);
    expect(fixture.componentInstance.followUpDraft()).toBe('Waiting for supplier');
    expect(fixture.componentInstance.error()).toContain('Refresh history');
  });

  it('keeps order details available if follow-up history fails to load', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    purchaseOrders.followUps.mockReturnValueOnce(throwError(() => ({ status: 500 })));
    fixture.componentInstance.loadFollowUps();
    fixture.detectChanges();
    expect(fixture.componentInstance.detail()?.id).toBe(42);
    expect(fixture.nativeElement.textContent).toContain('Could not load follow-ups');
    fixture.componentInstance.loadFollowUps();
    expect(fixture.componentInstance.followUpError()).toBe(false);
  });

  it('does not switch orders while a follow-up save is in progress', async () => {
    const { fixture, purchaseOrders } = await setup({ query: { orderId: '42' } });
    const pending = new Subject<PurchaseOrderFollowUp>();
    purchaseOrders.addFollowUp.mockReturnValueOnce(pending);
    fixture.componentInstance.followUpDraft.set('Contacted supplier');
    fixture.componentInstance.addFollowUp(order);
    fixture.componentInstance.open(99);
    expect(purchaseOrders.get).not.toHaveBeenCalledWith(99);
    pending.next(followUp);
    pending.complete();
    expect(purchaseOrders.followUps).toHaveBeenLastCalledWith(42, 0);
  });
});
