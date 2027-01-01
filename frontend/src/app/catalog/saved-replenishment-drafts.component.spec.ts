import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { InventoryItem } from '../models/product.model';
import { ReplenishmentDraft, ReplenishmentSelection } from '../models/replenishment-draft.model';
import { ReplenishmentDraftService } from '../services/replenishment-draft.service';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { SavedReplenishmentDraftsComponent } from './saved-replenishment-drafts.component';

describe('SavedReplenishmentDraftsComponent', () => {
  const item: InventoryItem = {
    id: 2, productId: 1, name: 'Chair', sku: 'CHAIR-BLUE', size: 'M', color: 'Blue',
    stockQuantity: 2, reorderPoint: 3, replenishmentTarget: 10, incomingQuantity: '0',
    suggestedOrderQuantity: 8, preferredSupplier: { id: 7, name: 'Acme', active: true },
  };
  const draft: ReplenishmentDraft = {
    id: 11, revision: 0, supplierId: 7, supplierName: 'Acme', supplierActive: true,
    purchaseOrderId: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z',
    costCurrency: null, estimatedTotal: null,
    lines: [{ productId: 2, sku: item.sku, productName: item.name, size: item.size, color: item.color,
      quantity: 3, inventory: item, unitCost: null, estimatedLineTotal: null }],
  };
  const page = { items: [draft], page: 0, size: 20, totalElements: 1, totalPages: 1 };

  async function setup() {
    const service = {
      list: vi.fn(() => of(page)),
      get: vi.fn(() => of(draft)),
      update: vi.fn(() => of({ ...draft, revision: 1 })),
      convert: vi.fn(() => of({ id: 42 })),
      delete: vi.fn(() => of(undefined)),
    };
    await TestBed.configureTestingModule({
      imports: [SavedReplenishmentDraftsComponent],
      providers: [
        provideRouter([]),
        { provide: ReplenishmentDraftService, useValue: service },
        { provide: PurchaseOrderService, useValue: { costSuggestion: vi.fn(() => of({ suggestion: {
          orderId: 10, createdAt: '2026-01-01T00:00:00Z', currency: 'EUR', unitCost: '1.50', status: 'OPEN',
        } })) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SavedReplenishmentDraftsComponent);
    fixture.detectChanges();
    return { fixture, service };
  }

  it('resumes a draft, refreshes suggestions without replacing edits, and saves copied SKUs', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    component.setQuantity(2, 5);
    service.get.mockReturnValueOnce(of({ ...draft, lines: [{ ...draft.lines[0],
      inventory: { ...item, stockQuantity: 4, suggestedOrderQuantity: 6 } }] }));
    component.refreshSuggestions();
    expect(component.lines()[0].quantity).toBe(5);
    expect(component.lines()[0].inventory?.suggestedOrderQuantity).toBe(6);
    const selection: ReplenishmentSelection = {
      item: { ...item, id: 3, sku: 'CHAIR-RED' }, supplier: { id: 7, name: 'Acme' }, quantity: null,
    };
    component.selections = [selection];
    component.copySelected();
    expect(component.lines()).toHaveLength(2);
    component.save();
    expect(service.update).toHaveBeenCalledWith(11, 0, [{ productId: 2, quantity: 5, unitCost: null }, { productId: 3, quantity: null, unitCost: null }], null);
    expect(component.detail()?.revision).toBe(1);
    expect(component.dirty()).toBe(false);
  });

  it('prevents copying costs in another currency and saves matching costs', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    component.selections = [{
      item: { ...item, id: 3 }, supplier: { id: 7, name: 'Acme' }, quantity: 2,
      unitCost: '1.50', costCurrency: 'EUR',
    }];
    component.setCurrency('USD');
    component.copySelected();
    expect(component.lines()).toHaveLength(1);
    expect(component.error()).toContain('match');
    component.setCurrency('eur');
    component.setCost(2, '0.00');
    component.copySelected();
    expect(component.estimate(component.lines())).toBe('3.00');
    component.save();
    expect(service.update).toHaveBeenCalledWith(11, 0,
      [{ productId: 2, quantity: 3, unitCost: '0.00' }, { productId: 3, quantity: 2, unitCost: '1.50' }], 'EUR');
  });

  it('applies a historical cost to a saved draft and requires saving it', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (text: string) => Array.from(element.querySelectorAll('button'))
      .find(candidate => candidate.textContent?.trim() === text)!;
    button('Check previous cost for CHAIR-BLUE').click();
    fixture.detectChanges();
    button('Use previous cost for CHAIR-BLUE').click();
    expect(component.dirty()).toBe(true);
    expect(component.costCurrency()).toBe('EUR');
    component.save();
    expect(service.update).toHaveBeenCalledWith(11, 0,
      [{ productId: 2, quantity: 3, unitCost: '1.50' }], 'EUR');
  });

  it('safely retries an uncertain conversion of the same saved revision', async () => {
    const { fixture, service } = await setup();
    service.convert.mockReturnValueOnce(throwError(() => ({ status: 0 }))).mockReturnValueOnce(of({ id: 42 }));
    const component = fixture.componentInstance;
    const refreshed = vi.fn();
    component.orderCreated.subscribe(refreshed);
    component.open(11);
    component.convert();
    expect(component.error()).toContain('safely retry');
    component.convert();
    expect(service.convert.mock.calls).toEqual([[11, 0], [11, 0]]);
    expect(component.detail()?.purchaseOrderId).toBe(42);
    expect(refreshed).toHaveBeenCalledOnce();
    component.convert();
    expect(service.convert).toHaveBeenCalledTimes(2);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('a[href="/admin/purchase-orders?orderId=42"]')).not.toBeNull();
  });

  it('preserves local edits if another session changes the draft', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    component.setQuantity(2, 6);
    service.get.mockReturnValueOnce(of({ ...draft, revision: 1 }));
    component.refreshSuggestions();
    expect(component.stale()).toBe(true);
    expect(component.lines()[0].quantity).toBe(6);
    component.save();
    expect(service.update).not.toHaveBeenCalled();
    component.open(11);
    expect(component.error()).toContain('Save or discard');
    component.close();
    component.open(11);
    expect(component.stale()).toBe(false);
    expect(component.lines()[0].quantity).toBe(3);
  });

  it('blocks edits and conversion while suggestions are refreshing', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    const pending = new Subject<ReplenishmentDraft>();
    service.get.mockReturnValueOnce(pending);
    component.refreshSuggestions();
    component.setQuantity(2, 4);
    component.convert();
    expect(component.lines()[0].quantity).toBe(3);
    expect(service.convert).not.toHaveBeenCalled();
    pending.next(draft);
    component.convert();
    expect(service.convert).toHaveBeenCalledWith(11, 0);
  });

  it('retains the editor after an uncertain update and requires a reload', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    component.setQuantity(2, 5);
    service.update.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    component.save();
    expect(component.lines()[0].quantity).toBe(5);
    expect(component.stale()).toBe(true);
    expect(component.error()).toContain('reopen');
  });

  it('keeps edits available when a cost currency is rejected', async () => {
    const { fixture, service } = await setup();
    const component = fixture.componentInstance;
    component.open(11);
    component.setCurrency('JPY');
    component.setCost(2, '1.00');
    service.update.mockReturnValueOnce(throwError(() => ({ status: 400 })));
    component.save();
    expect(component.stale()).toBe(false);
    expect(component.costCurrency()).toBe('JPY');
    expect(component.error()).toContain('currency');
  });

  it('requires missing quantities and deleted SKUs to be fixed before conversion', async () => {
    const { fixture, service } = await setup();
    service.get.mockReturnValueOnce(of({ ...draft, lines: [{ ...draft.lines[0], quantity: null }] }));
    const component = fixture.componentInstance;
    component.open(11);
    component.convert();
    expect(component.error()).toContain('quantity');
    component.close();
    service.get.mockReturnValueOnce(of({ ...draft, lines: [{ ...draft.lines[0], inventory: null }] }));
    component.open(11);
    component.convert();
    expect(component.error()).toContain('deleted SKUs');
    expect(service.convert).not.toHaveBeenCalled();
  });
});
