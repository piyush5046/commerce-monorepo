import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { CycleCount, CycleCountLine } from '../models/inventory-cycle-count.model';
import { InventoryItem } from '../models/product.model';
import { InventoryCycleCountService } from '../services/inventory-cycle-count.service';
import { ProductService } from '../services/product.service';
import { AdminInventoryCycleCountsComponent } from './admin-inventory-cycle-counts.component';

describe('AdminInventoryCycleCountsComponent', () => {
  const sku: InventoryItem = {
    id: 8, productId: 7, name: 'Chair', sku: 'CHAIR-BLUE', size: 'M', color: 'Blue',
    stockQuantity: 4, reorderPoint: null, replenishmentTarget: null,
    incomingQuantity: '0', suggestedOrderQuantity: null, preferredSupplier: null,
  };
  const line: CycleCountLine = {
    id: 13, productId: 8, sku: 'CHAIR-BLUE', productName: 'Chair', size: 'M', color: 'Blue',
    revision: 0, status: 'NEW', baselineStock: null, currentStock: 4, countedStock: null, variance: null,
    stale: false, identityChanged: false, startedAt: null, startedBy: null, countedAt: null, countedBy: null, appliedAt: null,
    appliedBy: null, adjustmentReason: null,
  };
  const count: CycleCount = {
    id: 42, createdBy: 'admin@example.com', createdAt: '2026-01-01T00:00:00Z',
    closedBy: null, closedAt: null, lines: [line],
  };
  const counting: CycleCount = { ...count, lines: [{
    ...line, revision: 1, status: 'COUNTING', baselineStock: 4,
    startedBy: 'admin@example.com', startedAt: '2026-01-01T00:00:00Z',
  }] };
  const counted: CycleCount = { ...counting, lines: [{
    ...counting.lines[0], revision: 2, status: 'COUNTED', countedStock: 2, variance: -2,
    countedBy: 'admin@example.com', countedAt: '2026-01-01T00:01:00Z',
  }] };
  const applied: CycleCount = { ...counted, lines: [{
    ...counted.lines[0], revision: 3, status: 'APPLIED', currentStock: 2,
    appliedBy: 'admin@example.com', appliedAt: '2026-01-01T00:02:00Z', adjustmentReason: 'Damaged',
  }] };

  async function setup() {
    const products = { getInventory: vi.fn(() => of({
      items: [sku], page: 0, size: 20, totalElements: 1, totalPages: 1,
    })) };
    const counts = {
      list: vi.fn(() => of({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
      get: vi.fn(() => of(count)), create: vi.fn(() => of(count)),
      start: vi.fn(() => of(counting)), count: vi.fn(() => of(counted)), apply: vi.fn(() => of(applied)),
      close: vi.fn(() => of({ ...count, closedBy: 'admin@example.com', closedAt: '2026-01-01T00:03:00Z' })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryCycleCountsComponent],
      providers: [provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap({}) } } },
        { provide: ProductService, useValue: products },
        { provide: InventoryCycleCountService, useValue: counts },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryCycleCountsComponent);
    fixture.detectChanges();
    return { fixture, counts };
  }

  it('creates a session, records a count, then explicitly approves its variance', async () => {
    const { fixture, counts } = await setup();
    const component = fixture.componentInstance;
    expect(fixture.nativeElement.textContent).toContain('sellable, unreserved units');
    component.select(sku, true);
    component.create();
    expect(counts.create).toHaveBeenCalledWith({ requestKey: expect.any(String), productIds: [8] });
    component.start(component.detail()!.lines[0]);
    expect(counts.start).toHaveBeenCalledWith(42, 13, 0);
    component.record(component.detail()!.lines[0], 2);
    expect(counts.count).toHaveBeenCalledWith(42, 13, 1, 2);
    expect(counts.apply).not.toHaveBeenCalled();
    expect(component.detail()!.lines[0].variance).toBe(-2);
    component.apply(component.detail()!.lines[0], ' Damaged ');
    expect(counts.apply).toHaveBeenCalledWith(42, 13, 2, 'Damaged');
    expect(component.detail()!.lines[0].status).toBe('APPLIED');
  });

  it('retains the original session creation request after an uncertain response', async () => {
    const { fixture, counts } = await setup();
    counts.create.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    const component = fixture.componentInstance;
    component.select(sku, true);
    component.create();
    const request = component.pendingCreate();
    expect(request).not.toBeNull();
    component.retryCreate();
    expect(counts.create).toHaveBeenLastCalledWith(request);
    expect(component.pendingCreate()).toBeNull();
  });

  it('rejects invalid counts, requires approval reason, and blocks stale approvals', async () => {
    const { fixture, counts } = await setup();
    const component = fixture.componentInstance;
    component.detail.set(counting);
    component.record(counting.lines[0], 1.5);
    expect(counts.count).not.toHaveBeenCalled();
    component.detail.set(counted);
    component.apply(counted.lines[0], ' ');
    expect(counts.apply).not.toHaveBeenCalled();
    const stale = { ...counted.lines[0], stale: true };
    component.detail.set({ ...counted, lines: [stale] });
    component.apply(stale, 'Correction');
    expect(counts.apply).not.toHaveBeenCalled();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Stock changed since this count started');
  });

  it('refreshes the session after an uncertain or conflicting approval', async () => {
    const { fixture, counts } = await setup();
    counts.apply.mockReturnValueOnce(throwError(() => ({ status: 409 })));
    counts.get.mockReturnValue(of({ ...counted, lines: [{ ...counted.lines[0], stale: true }] }));
    const component = fixture.componentInstance;
    component.open(42);
    component.detail.set(counted);
    component.apply(counted.lines[0], 'Correction');
    expect(counts.get).toHaveBeenCalledTimes(2);
    expect(component.detail()!.lines[0].stale).toBe(true);
    expect(component.error()).toContain('Stock or count changed');
  });
});
