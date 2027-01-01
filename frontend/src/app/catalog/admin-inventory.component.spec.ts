import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { InventoryItem, InventoryPage } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { ReplenishmentDraftService } from '../services/replenishment-draft.service';
import { SupplierService } from '../services/supplier.service';
import { AdminInventoryComponent } from './admin-inventory.component';

describe('AdminInventoryComponent', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      { provide: PurchaseOrderService, useValue: { create: vi.fn() } },
      { provide: ReplenishmentDraftService, useValue: { create: vi.fn() } },
    ] });
  });

  const item: InventoryItem = {
    id: 2, productId: 1, name: 'Chair', sku: 'CHAIR-BLUE',
    size: 'M', color: 'Blue', stockQuantity: 3, reorderPoint: null,
    replenishmentTarget: null, incomingQuantity: '0', suggestedOrderQuantity: null, preferredSupplier: null,
  };
  const page: InventoryPage = { items: [item], page: 0, size: 20, totalElements: 1, totalPages: 1 };

  it('displays and filters variant inventory and saves an expected stock quantity', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateStock: vi.fn(() => of({ ...item, stockQuantity: 8 })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('CHAIR-BLUE');
    expect(element.textContent).toContain('M / Blue');
    expect(element.textContent).toContain('Low stock');

    fixture.componentInstance.applyFilters(' chair ', 'low_stock', 3);
    expect(service.getInventory).toHaveBeenLastCalledWith('low_stock', 3, 'chair', 0);
    const quantity = element.querySelector<HTMLInputElement>('td input')!;
    quantity.value = '8';
    element.querySelector<HTMLButtonElement>('td button')!.click();
    expect(service.updateStock).toHaveBeenCalledWith(2, 3, 8);
    expect(service.getInventory).toHaveBeenCalledTimes(3);
    expect(fixture.componentInstance.message()).toContain('Stock updated');
  });

  it('rejects invalid quantities and requires a refresh after a conflict', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateStock: vi.fn(() => throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.update(item, -1);
    fixture.componentInstance.update(item, 1.5);
    expect(service.updateStock).not.toHaveBeenCalled();
    expect(fixture.componentInstance.error()).toContain('whole stock quantity');
    fixture.componentInstance.update(item, 4);
    expect(fixture.componentInstance.error()).toContain('Refresh');
    expect(service.getInventory).toHaveBeenCalledTimes(1);
    fixture.componentInstance.load();
    expect(service.getInventory).toHaveBeenCalledTimes(2);
  });

  it('ignores a stale response when filters change', async () => {
    const oldRequest = new Subject<InventoryPage>();
    const service = {
      getInventory: vi.fn().mockReturnValueOnce(oldRequest).mockReturnValue(of({ ...page, items: [] })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.applyFilters('', 'out_of_stock', 5);
    oldRequest.next(page);
    expect(fixture.componentInstance.inventory()?.items).toEqual([]);
  });

  it('opens the replenishment queue and saves or disables a SKU reorder point', async () => {
    const configured = { ...item, stockQuantity: 0, reorderPoint: 2 };
    const service = {
      getInventory: vi.fn(() => of({ ...page, items: [configured] })),
      updateReorderPoint: vi.fn(() => of(configured)),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    Array.from(element.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'View replenishment queue')!.click();
    fixture.detectChanges();
    expect(service.getInventory).toHaveBeenLastCalledWith('reorder', 5, '', 0);
    expect(element.textContent).toContain('2 below reorder point');

    fixture.componentInstance.saveReorderPoint(configured, Number.NaN);
    expect(service.updateReorderPoint).not.toHaveBeenCalled();
    expect(fixture.componentInstance.error()).toContain('whole reorder point');
    const point = element.querySelectorAll<HTMLInputElement>('td input')[1];
    point.value = '4';
    Array.from(element.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Save reorder point')!.click();
    expect(service.updateReorderPoint).toHaveBeenCalledWith(configured.id, 2, 4);
    fixture.detectChanges();
    Array.from(element.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Disable reorder point')!.click();
    expect(service.updateReorderPoint).toHaveBeenLastCalledWith(configured.id, 2, null);
    expect(fixture.componentInstance.message()).toContain('disabled');
  });

  it('asks for a refresh when another administrator changes the reorder point', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateReorderPoint: vi.fn(() => throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.saveReorderPoint(item, 3);
    expect(fixture.componentInstance.error()).toContain('Refresh');
  });

  it('shows incoming stock and saves or disables a guarded replenishment target', async () => {
    const configured = { ...item, replenishmentTarget: 12, incomingQuantity: '9007199254740993',
      suggestedOrderQuantity: 0 };
    const service = {
      getInventory: vi.fn(() => of({ ...page, items: [configured] })),
      updateReplenishmentTarget: vi.fn(() => of(configured)),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Incoming: 9007199254740993');
    expect(element.textContent).toContain('Suggested order: 0');
    expect(element.textContent).toContain('Target covered');
    fixture.componentInstance.saveTarget(configured, 1.5);
    expect(service.updateReplenishmentTarget).not.toHaveBeenCalled();
    fixture.componentInstance.saveTarget(configured, 15);
    expect(service.updateReplenishmentTarget).toHaveBeenLastCalledWith(2, 12, 15);
    fixture.componentInstance.saveTarget(configured, null);
    expect(service.updateReplenishmentTarget).toHaveBeenLastCalledWith(2, 12, null);
  });

  it('requires refresh when a replenishment target changed', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateReplenishmentTarget: vi.fn(() => throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.saveTarget(item, 10);
    expect(fixture.componentInstance.error()).toContain('Refresh');
  });

  it('shows archived preferences and assigns or clears a supplier for a SKU', async () => {
    const archived = { id: 9, name: 'Old supplier', active: false };
    const current = { ...item, preferredSupplier: archived };
    const selected = { id: 7, name: 'Active supplier', active: true, contactName: null, email: null, phone: null, revision: 0 };
    const service = {
      getInventory: vi.fn(() => of({ ...page, items: [current] })),
      updatePreferredSupplier: vi.fn(() => of(current)),
    };
    const suppliers = { list: vi.fn(() => of({ items: [selected], page: 0, size: 20, totalElements: 1, totalPages: 1 })) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }, { provide: SupplierService, useValue: suppliers }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (label: string) => Array.from(element.querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === label)!;
    expect(element.textContent?.replace(/\s+/g, ' ')).toContain('Old supplier (archived)');
    button('Choose preferred supplier').click();
    fixture.detectChanges();
    button('Choose from supplier directory').click();
    fixture.detectChanges();
    expect(suppliers.list).toHaveBeenCalledWith('', 0, 'active');
    button('Select supplier #7').click();
    expect(service.updatePreferredSupplier).toHaveBeenCalledWith(2, 9, 7);
    fixture.detectChanges();
    button('Clear preferred supplier').click();
    expect(service.updatePreferredSupplier).toHaveBeenLastCalledWith(2, 9, null);
  });

  it('requires a successful refresh after an uncertain preferred supplier change', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updatePreferredSupplier: vi.fn(() => throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const selected = { id: 7, name: 'Supplier', active: true, contactName: null, email: null, phone: null, revision: 0 };
    fixture.componentInstance.savePreferredSupplier(item, selected);
    expect(fixture.componentInstance.error()).toContain('Refresh');
    fixture.componentInstance.savePreferredSupplier(item, selected);
    expect(service.updatePreferredSupplier).toHaveBeenCalledTimes(1);
    fixture.componentInstance.load();
    fixture.componentInstance.savePreferredSupplier(item, selected);
    expect(service.updatePreferredSupplier).toHaveBeenCalledTimes(2);
  });

  it('applies a previous cost only to the matching supplier group', async () => {
    const first = { ...item, reorderPoint: 4, suggestedOrderQuantity: 6,
      preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const second = { ...first, id: 3, sku: 'CHAIR-RED',
      preferredSupplier: { id: 8, name: 'Other', active: true } };
    const inventory = { getInventory: vi.fn(() => of({ ...page, items: [first, second] })) };
    const orders = { create: vi.fn(), costSuggestion: vi.fn(() => of({ suggestion: {
      orderId: 12, createdAt: '2026-01-01T00:00:00Z', currency: 'USD', unitCost: '3.50', status: 'OPEN',
    } })) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: inventory },
        { provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.toggleDraft(first, true);
    fixture.componentInstance.toggleDraft(second, true);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (text: string) => Array.from(element.querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === text)!;
    button('Check previous cost for CHAIR-BLUE').click();
    fixture.detectChanges();
    button('Use previous cost for CHAIR-BLUE').click();
    expect(orders.costSuggestion).toHaveBeenCalledWith(7, 2);
    expect(fixture.componentInstance.draft().map(line => [line.unitCost, line.costCurrency]))
      .toEqual([['3.50', 'USD'], ['', '']]);
  });

  it('groups selected queue SKUs by supplier and creates only the confirmed group', async () => {
    const first = { ...item, reorderPoint: 4, suggestedOrderQuantity: 6, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const second = { ...first, id: 3, sku: 'CHAIR-RED', suggestedOrderQuantity: 0 };
    const third = { ...first, id: 4, sku: 'DESK', preferredSupplier: { id: 8, name: 'Acme', active: true } };
    const noSupplier = { ...first, id: 5, sku: 'NO-SUPPLIER', preferredSupplier: null };
    const archived = { ...first, id: 6, sku: 'ARCHIVED', preferredSupplier: { id: 9, name: 'Old', active: false } };
    const inventory = { getInventory: vi.fn(() => of({ ...page, items: [first, second, third, noSupplier, archived] })) };
    const pending = new Subject<{ id: number }>();
    const orders = { create: vi.fn(() => pending) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: inventory },
        { provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.showReplenishment();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const boxes = Array.from(element.querySelectorAll<HTMLInputElement>('input[type=checkbox]'));
    expect(boxes).toHaveLength(5);
    expect(boxes[3].disabled).toBe(true);
    expect(boxes[4].disabled).toBe(true);
    boxes[0].click();
    boxes[1].click();
    boxes[2].click();
    fixture.detectChanges();
    expect(component.draftGroups().map(group => [group.supplier.id, group.lines.length])).toEqual([[7, 2], [8, 1]]);
    expect(component.draft()[0].quantity).toBe(6);
    expect(component.draft()[1].quantity).toBeNull();
    const section = Array.from(element.querySelectorAll('section'))
      .find(candidate => candidate.querySelector('h4')?.textContent?.includes('#7'))!;
    const create = Array.from(section.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Create order for Acme')!;
    create.click();
    expect(orders.create).not.toHaveBeenCalled();
    expect(component.error()).toContain('positive whole quantity');
    const quantity = Array.from(section.querySelectorAll('label'))
      .find(label => label.textContent?.includes('Order quantity for CHAIR-RED'))!.querySelector('input')!;
    quantity.value = '1.5';
    quantity.dispatchEvent(new Event('input', { bubbles: true }));
    create.click();
    expect(orders.create).not.toHaveBeenCalled();
    quantity.value = '3';
    quantity.dispatchEvent(new Event('input', { bubbles: true }));
    create.click();
    expect(orders.create).toHaveBeenCalledWith(null, [{ productId: 2, quantity: 6, unitCost: null }, { productId: 3, quantity: 3, unitCost: null }], null, 7, null);
    component.createSupplierOrder(8);
    expect(orders.create).toHaveBeenCalledTimes(1);
    pending.next({ id: 42 });
    expect(component.draftGroups().map(group => group.supplier.id)).toEqual([8]);
    expect(component.lastCreatedOrderId()).toBe(42);
    expect(component.message()).toContain('not been sent');
    fixture.detectChanges();
    expect(element.querySelector('a[href="/admin/purchase-orders?orderId=42"]')).not.toBeNull();
  });

  it('preserves selected SKUs across pages and limits each order to 50 distinct SKUs', async () => {
    const supplier = { id: 7, name: 'Acme', active: true };
    const configured = { ...item, reorderPoint: 4, preferredSupplier: supplier };
    const service = { getInventory: vi.fn(() => of({ ...page, items: [configured] })) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.showReplenishment();
    for (let id = 1; id <= 50; id++) component.toggleDraft({ ...configured, id, sku: `SKU-${id}` }, true);
    component.changePage(1);
    expect(component.draft()).toHaveLength(50);
    component.toggleDraft({ ...configured, id: 51, sku: 'SKU-51' }, true);
    expect(component.draft()).toHaveLength(50);
    expect(component.error()).toContain('at most 50');
    component.removeDraftLine(1);
    component.toggleDraft({ ...configured, id: 51, sku: 'SKU-51' }, true);
    expect(component.draft()).toHaveLength(50);
  });

  it('keeps drafts and blocks retries when creation outcome is uncertain', async () => {
    const configured = { ...item, suggestedOrderQuantity: 2, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const service = { getInventory: vi.fn(() => of(page)) };
    const orders = { create: vi.fn(() => throwError(() => ({ status: 0 }))) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service },
        { provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.toggleDraft(configured, true);
    component.createSupplierOrder(7);
    expect(component.draft()).toHaveLength(1);
    expect(component.uncertainSuppliers().has(7)).toBe(true);
    component.createSupplierOrder(7);
    expect(orders.create).toHaveBeenCalledTimes(1);
    component.removeDraftLine(configured.id);
    component.setDraftQuantity(configured.id, 9);
    expect(component.draft()[0].quantity).toBe(2);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Check purchase orders');
    const quantity = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input[type=number]'))
      .find(input => input.parentElement?.textContent?.includes('Order quantity for CHAIR-BLUE'));
    expect(quantity?.disabled).toBe(true);
    const acknowledge = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'I checked orders; allow another attempt')!;
    acknowledge.click();
    component.createSupplierOrder(7);
    expect(orders.create).toHaveBeenCalledTimes(2);
  });

  it('retains the draft on a rejected archived supplier without marking it uncertain', async () => {
    const configured = { ...item, suggestedOrderQuantity: 2, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const service = { getInventory: vi.fn(() => of(page)) };
    const orders = { create: vi.fn(() => throwError(() => ({ status: 409 }))) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service },
        { provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.toggleDraft(configured, true);
    component.createSupplierOrder(7);
    expect(component.draft()).toHaveLength(1);
    expect(component.uncertainSuppliers().size).toBe(0);
    expect(component.error()).toContain('archived');
  });

  it('saves one supplier group and leaves other unsaved groups in place', async () => {
    const first = { ...item, suggestedOrderQuantity: null, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const second = { ...first, id: 3, sku: 'DESK', preferredSupplier: { id: 8, name: 'Other', active: true } };
    const inventory = { getInventory: vi.fn(() => of({ ...page, items: [first, second] })) };
    const saved = {
      create: vi.fn(() => of({ id: 11 })),
      list: vi.fn(() => of({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: inventory },
        { provide: ReplenishmentDraftService, useValue: saved }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.toggleDraft(first, true);
    component.toggleDraft(second, true);
    fixture.detectChanges();
    const button = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === 'Save draft for Acme')!;
    button.click();
    expect(saved.create).toHaveBeenCalledWith(7, [{ productId: 2, quantity: null, unitCost: null }], null);
    expect(component.draftGroups().map(group => group.supplier.id)).toEqual([8]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('My saved replenishment drafts');
    expect(fixture.nativeElement.textContent).toContain('Draft #11 saved');
  });

  it('saves the cost and currency belonging to the selected supplier group', async () => {
    const first = { ...item, suggestedOrderQuantity: 2, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const second = { ...first, id: 3, preferredSupplier: { id: 8, name: 'Other', active: true } };
    const inventory = { getInventory: vi.fn(() => of(page)) };
    const saved = { create: vi.fn(() => of({ id: 11 })), list: vi.fn(() => of({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })) };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: inventory },
        { provide: ReplenishmentDraftService, useValue: saved }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.toggleDraft(first, true);
    component.toggleDraft(second, true);
    component.setDraftCurrency(7, 'usd');
    component.setDraftCost(first.id, '4.25');
    expect(component.draftGroups()[1].lines[0].costCurrency).toBe('');
    component.saveDraft(7);
    expect(saved.create).toHaveBeenCalledWith(7, [{ productId: first.id, quantity: 2, unitCost: '4.25' }], 'USD');
  });

  it('blocks another save and order creation after an uncertain draft save until checked', async () => {
    const configured = { ...item, suggestedOrderQuantity: 2, preferredSupplier: { id: 7, name: 'Acme', active: true } };
    const inventory = { getInventory: vi.fn(() => of(page)) };
    const saved = {
      create: vi.fn(() => throwError(() => ({ status: 0 }))),
      list: vi.fn(() => of({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
    };
    const orders = { create: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: inventory },
        { provide: ReplenishmentDraftService, useValue: saved }, { provide: PurchaseOrderService, useValue: orders }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.toggleDraft(configured, true);
    component.saveDraft(7);
    component.saveDraft(7);
    component.createSupplierOrder(7);
    component.removeDraftLine(configured.id);
    expect(saved.create).toHaveBeenCalledTimes(1);
    expect(orders.create).not.toHaveBeenCalled();
    expect(component.draft()).toHaveLength(1);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Check your saved drafts');
    component.allowSaveRetry(7);
    component.saveDraft(7);
    expect(saved.create).toHaveBeenCalledTimes(2);
  });
});
