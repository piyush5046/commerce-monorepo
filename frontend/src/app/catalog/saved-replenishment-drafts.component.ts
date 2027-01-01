import { Component, EventEmitter, inject, Input, OnChanges, OnDestroy, OnInit, Output, signal, SimpleChanges } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import {
  ReplenishmentDraft, ReplenishmentDraftLine, ReplenishmentDraftLineInput, ReplenishmentDraftPage, ReplenishmentSelection,
} from '../models/replenishment-draft.model';
import { ReplenishmentDraftService } from '../services/replenishment-draft.service';
import { PurchaseCostSuggestion } from '../models/purchase-order.model';
import { SupplierCostSuggestionComponent } from './supplier-cost-suggestion.component';
import { costValue, estimate, hasCosts, suggestionConflicts, validCosts } from './purchase-order-costs';

@Component({
  selector: 'app-saved-replenishment-drafts',
  standalone: true,
  imports: [RouterLink, SupplierCostSuggestionComponent],
  template: `
    <h3>My saved replenishment drafts</h3>
    <p>Only your administrator account can access these drafts. Creating an order from a saved draft is safe to retry.</p>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (listLoading()) {
      <p>Loading saved drafts...</p>
    } @else if (listFailed()) {
      <p>Could not load saved drafts. <button type="button" (click)="loadList()">Retry saved drafts</button></p>
    } @else if (page(); as result) {
      @for (draft of result.items; track draft.id) {
        <p>Draft #{{ draft.id }} — {{ draft.supplierName }} (#{{ draft.supplierId }})
          @if (!draft.supplierActive) { (archived) }
          @if (draft.purchaseOrderId) { — Converted to order #{{ draft.purchaseOrderId }} }
          <button type="button" (click)="open(draft.id)" [disabled]="busy() || detailLoading()">Open draft #{{ draft.id }}</button>
        </p>
      } @empty { <p>No saved drafts.</p> }
      <p>Page {{ result.totalPages ? result.page + 1 : 0 }} of {{ result.totalPages }}</p>
      <button type="button" (click)="changePage(result.page - 1)" [disabled]="result.page === 0">Previous drafts</button>
      <button type="button" (click)="changePage(result.page + 1)" [disabled]="result.page + 1 >= result.totalPages">Next drafts</button>
      <button type="button" (click)="loadList()">Refresh saved drafts</button>
    }

    @if (detailLoading()) { <p>Loading draft...</p> }
    @if (detail(); as draft) {
      <section>
        <h4>Draft #{{ draft.id }} — {{ draft.supplierName }} (#{{ draft.supplierId }})</h4>
        @if (!draft.supplierActive) { <p>Supplier is archived; reactivate it before creating an order.</p> }
        @if (draft.purchaseOrderId; as orderId) {
          <p>Converted: <a routerLink="/admin/purchase-orders" [queryParams]="{ orderId }">View purchase order #{{ orderId }}</a></p>
        } @else {
          <p>Suggestions are snapshots. Refresh saved SKU suggestions before reviewing; edited quantities are preserved.</p>
          <button type="button" (click)="refreshSuggestions()" [disabled]="busy() || detailLoading()">Refresh suggestions</button>
          <button type="button" (click)="copySelected()" [disabled]="busy() || detailLoading() || stale()">Copy selected queue SKUs for this supplier</button>
          <p>Copied SKUs remain in the unsaved queue group until removed there.</p>
        }
        @if (!draft.purchaseOrderId) {
          <label>Cost currency for saved draft (optional, e.g. USD)
            <input #currency maxlength="3" [value]="costCurrency()" (input)="setCurrency(currency.value)"
              [disabled]="busy() || detailLoading() || stale()" />
          </label>
          <p>Optional estimates use a two-decimal currency and do not affect stock valuation or payments.</p>
        } @else { <p>Cost currency: {{ costCurrency() || 'Not set' }}</p> }
        @for (line of lines(); track line.productId) {
          <p>{{ line.sku }} — {{ line.productName }} / {{ optionLabel(line.size, line.color) }}
            @if (line.inventory; as item) {
              · Stock: {{ item.stockQuantity }} · Incoming: {{ item.incomingQuantity }}
              · Suggested: {{ item.suggestedOrderQuantity ?? 'not set' }}
            } @else { · SKU deleted; remove it before creating an order. }
            @if (!draft.purchaseOrderId) {
              <label>Quantity for saved {{ line.sku }}
                <input #quantity type="number" min="1" max="2147483647" step="1" [value]="line.quantity ?? ''"
                  (input)="setQuantity(line.productId, quantity.valueAsNumber)" [disabled]="busy() || detailLoading() || stale()" />
              </label>
              <label>Unit cost for saved {{ line.sku }}
                <input #unitCost type="text" inputmode="decimal" [value]="line.unitCost ?? ''"
                  (input)="setCost(line.productId, unitCost.value)" [disabled]="busy() || detailLoading() || stale()" />
              </label>
              @if (line.inventory) {
                <app-supplier-cost-suggestion [supplierId]="draft.supplierId" [productId]="line.productId"
                  [sku]="line.sku" [currency]="costCurrency()" [hasCosts]="hasCosts(lines())"
                  [disabled]="busy() || detailLoading() || stale()"
                  (costSelected)="applySuggestedCost(draft.supplierId, line.productId, $event)" />
              }
              <button type="button" (click)="removeLine(line.productId)" [disabled]="busy() || detailLoading() || stale()">Remove saved {{ line.sku }}</button>
            } @else { · Quantity: {{ line.quantity }} · Unit cost: {{ line.unitCost ?? 'Not set' }} }
            · Line estimate: {{ estimate([line]) ?? 'Incomplete' }}
          </p>
        } @empty { <p>No SKUs selected. Add at least one before saving.</p> }
        <p>Estimated total: {{ estimate(lines()) ?? 'Incomplete' }} {{ costCurrency().toUpperCase() }}</p>
        @if (!draft.purchaseOrderId) {
          @if (stale()) { <p>Changes remain visible. Close and reopen the draft to load the latest saved version.</p> }
          <button type="button" (click)="save()" [disabled]="busy() || detailLoading() || stale() || !dirty()">Save changes</button>
          <button type="button" (click)="convert()" [disabled]="busy() || detailLoading() || stale() || dirty()">Create order from saved draft</button>
          @if (dirty()) { <p>Save changes before creating an order.</p> }
          @if (confirmDelete()) {
            <p>Discard this saved draft?</p>
            <button type="button" (click)="deleteDraft()" [disabled]="busy() || detailLoading() || stale()">Confirm discard saved draft</button>
            <button type="button" (click)="confirmDelete.set(false)">Keep saved draft</button>
          } @else {
            <button type="button" (click)="confirmDelete.set(true)" [disabled]="busy() || detailLoading() || stale()">Discard saved draft</button>
          }
        }
        <button type="button" (click)="close()" [disabled]="busy()">{{ dirty() ? 'Discard unsaved edits and close' : 'Close draft' }}</button>
      </section>
    }
  `,
})
export class SavedReplenishmentDraftsComponent implements OnInit, OnChanges, OnDestroy {
  @Input() reloadToken = 0;
  @Input() selections: ReplenishmentSelection[] = [];
  @Output() orderCreated = new EventEmitter<void>();
  private readonly drafts = inject(ReplenishmentDraftService);
  private listRequest?: Subscription;
  private detailRequest?: Subscription;
  private actionRequest?: Subscription;
  private pageNumber = 0;
  readonly page = signal<ReplenishmentDraftPage | null>(null);
  readonly detail = signal<ReplenishmentDraft | null>(null);
  readonly lines = signal<ReplenishmentDraftLine[]>([]);
  readonly costCurrency = signal('');
  readonly estimate = estimate;
  readonly hasCosts = hasCosts;
  readonly dirty = signal(false);
  readonly stale = signal(false);
  readonly busy = signal(false);
  readonly listLoading = signal(false);
  readonly listFailed = signal(false);
  readonly detailLoading = signal(false);
  readonly confirmDelete = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void { this.loadList(); }
  ngOnChanges(changes: SimpleChanges): void {
    if (changes['reloadToken'] && !changes['reloadToken'].firstChange) this.loadList();
  }
  ngOnDestroy(): void {
    this.listRequest?.unsubscribe();
    this.detailRequest?.unsubscribe();
    this.actionRequest?.unsubscribe();
  }

  changePage(page: number): void { this.pageNumber = page; this.loadList(); }

  loadList(): void {
    this.listRequest?.unsubscribe();
    this.listLoading.set(true);
    this.listFailed.set(false);
    this.listRequest = this.drafts.list(this.pageNumber).subscribe({
      next: result => {
        if (result.items.length === 0 && result.page > 0) {
          this.pageNumber = Math.max(0, result.totalPages - 1);
          this.loadList();
          return;
        }
        this.page.set(result);
        this.listLoading.set(false);
      },
      error: () => { this.listLoading.set(false); this.listFailed.set(true); },
    });
  }

  open(id: number): void {
    if (this.busy() || this.detailLoading()) return;
    if (this.dirty()) {
      this.error.set('Save or discard your unsaved edits before opening another draft.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(true);
    this.detailRequest = this.drafts.get(id).subscribe({
      next: draft => {
        this.detail.set(draft);
        this.lines.set(draft.lines);
        this.costCurrency.set(draft.costCurrency ?? '');
        this.stale.set(false);
        this.confirmDelete.set(false);
        this.detailLoading.set(false);
      },
      error: () => { this.detailLoading.set(false); this.error.set('Could not load this draft. Refresh the list and retry.'); },
    });
  }

  close(): void {
    if (this.busy()) return;
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(false);
    this.detail.set(null);
    this.lines.set([]);
    this.costCurrency.set('');
    this.dirty.set(false);
    this.stale.set(false);
    this.confirmDelete.set(false);
    this.error.set(null);
  }

  refreshSuggestions(): void {
    const current = this.detail();
    if (!current || this.busy() || this.detailLoading() || current.purchaseOrderId !== null) return;
    this.detailLoading.set(true);
    this.error.set(null);
    this.detailRequest?.unsubscribe();
    this.detailRequest = this.drafts.get(current.id).subscribe({
      next: refreshed => {
        this.detailLoading.set(false);
        if (refreshed.revision !== current.revision || refreshed.purchaseOrderId !== null) {
          this.stale.set(true);
          this.error.set('This draft changed or was converted in another session.');
          this.loadList();
          return;
        }
        const byId = new Map(refreshed.lines.map(line => [line.productId, line]));
        this.lines.update(lines => lines.map(line => ({
          ...line, inventory: byId.get(line.productId)?.inventory ?? (byId.has(line.productId) ? null : line.inventory),
        })));
        this.detail.set(refreshed);
        this.stale.set(false);
        this.message.set('Saved SKU suggestions refreshed. Quantities were not changed.');
      },
      error: () => { this.detailLoading.set(false); this.error.set('Could not refresh suggestions.'); },
    });
  }

  setQuantity(productId: number, quantity: number): void {
    if (this.busy() || this.detailLoading() || this.stale()) return;
    this.lines.update(lines => lines.map(line => line.productId === productId
      ? { ...line, quantity: Number.isNaN(quantity) ? null : quantity } : line));
    this.dirty.set(true);
  }

  setCost(productId: number, unitCost: string): void {
    if (this.busy() || this.detailLoading() || this.stale()) return;
    this.lines.update(lines => lines.map(line => line.productId === productId ? { ...line, unitCost } : line));
    this.dirty.set(true);
  }

  applySuggestedCost(supplierId: number, productId: number, cost: PurchaseCostSuggestion): void {
    const draft = this.detail();
    if (!draft || draft.supplierId !== supplierId || draft.purchaseOrderId !== null
      || this.busy() || this.detailLoading() || this.stale()
      || !this.lines().some(line => line.productId === productId && line.inventory)
      || suggestionConflicts(this.costCurrency(), hasCosts(this.lines()), cost.currency)) return;
    if (!costValue(this.costCurrency())) this.setCurrency(cost.currency);
    this.setCost(productId, cost.unitCost);
  }

  setCurrency(currency: string): void {
    if (this.busy() || this.detailLoading() || this.stale()) return;
    this.costCurrency.set(currency);
    this.dirty.set(true);
  }

  removeLine(productId: number): void {
    if (this.busy() || this.detailLoading() || this.stale()) return;
    this.lines.update(lines => lines.filter(line => line.productId !== productId));
    this.dirty.set(true);
  }

  copySelected(): void {
    const draft = this.detail();
    if (!draft || this.busy() || this.detailLoading() || this.stale() || draft.purchaseOrderId !== null) return;
    const existing = new Set(this.lines().map(line => line.productId));
    const selected = this.selections.filter(line => line.supplier.id === draft.supplierId && !existing.has(line.item.id));
    if (!selected.length) {
      this.error.set('Select additional queue SKUs for this supplier first.');
      return;
    }
    if (this.lines().length + selected.length > 50) {
      this.error.set('A saved draft can contain at most 50 SKUs.');
      return;
    }
    if (selected.some(line => costValue(line.unitCost) &&
        (costValue(line.costCurrency)?.toUpperCase() ?? null) !== (costValue(this.costCurrency())?.toUpperCase() ?? null))) {
      this.error.set('Set the saved draft currency to match the queue group before copying costed SKUs.');
      return;
    }
    this.lines.update(lines => [...lines, ...selected.map(line => ({
      productId: line.item.id, sku: line.item.sku, productName: line.item.name,
      size: line.item.size, color: line.item.color, quantity: line.quantity, inventory: line.item,
      unitCost: costValue(line.unitCost), estimatedLineTotal: null,
    }))]);
    this.dirty.set(true);
    this.error.set(null);
    this.message.set('Selected SKUs copied. Save changes to keep them in this draft.');
  }

  save(): void {
    const draft = this.detail();
    if (!draft || this.busy() || this.detailLoading() || this.stale() || !this.dirty() || draft.purchaseOrderId !== null) return;
    const lines: ReplenishmentDraftLineInput[] = [];
    if (this.lines().length < 1 || this.lines().length > 50) {
      this.error.set('A draft must contain between 1 and 50 SKUs.');
      return;
    }
    if (!validCosts(this.costCurrency(), this.lines())) {
      this.error.set('Enter a three-letter currency and valid nonnegative unit costs with at most two decimal places.');
      return;
    }
    for (const line of this.lines()) {
      const quantity = line.quantity;
      if (quantity !== null && (!Number.isInteger(quantity) || quantity < 1 || quantity > 2147483647)) {
        this.error.set('Enter a positive whole quantity or leave it blank for each SKU.');
        return;
      }
      lines.push({ productId: line.productId, quantity, unitCost: costValue(line.unitCost) });
    }
    this.error.set(null);
    this.message.set(null);
    this.busy.set(true);
    this.actionRequest = this.drafts.update(draft.id, draft.revision, lines, costValue(this.costCurrency())?.toUpperCase() ?? null).subscribe({
      next: saved => {
        this.busy.set(false);
        this.detail.set(saved);
        this.lines.set(saved.lines);
        this.costCurrency.set(saved.costCurrency ?? '');
        this.dirty.set(false);
        this.message.set('Draft changes saved.');
        this.loadList();
      },
      error: error => {
        this.busy.set(false);
        if (error.status === 400) {
          this.error.set('The update was rejected. Check the currency and unit costs.');
        } else {
          this.stale.set(true);
          this.error.set('Could not confirm the update, or this draft changed. Close and reopen it before trying again.');
        }
      },
    });
  }

  convert(): void {
    const draft = this.detail();
    if (!draft || this.busy() || this.detailLoading() || this.stale() || this.dirty() || draft.purchaseOrderId !== null) return;
    if (!draft.supplierActive) {
      this.error.set('The supplier is archived. Reactivate it and refresh suggestions before creating an order.');
      return;
    }
    if (this.lines().some(line => !line.inventory)) {
      this.error.set('Remove deleted SKUs and save the draft before creating an order.');
      return;
    }
    if (this.lines().some(line => line.quantity === null)) {
      this.error.set('Enter and save a quantity for every SKU before creating an order.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.busy.set(true);
    this.actionRequest = this.drafts.convert(draft.id, draft.revision).subscribe({
      next: order => {
        this.busy.set(false);
        this.detail.set({ ...draft, purchaseOrderId: order.id });
        this.message.set(`Purchase order #${order.id} created. It has not been sent to the supplier.`);
        this.loadList();
        this.orderCreated.emit();
      },
      error: error => {
        this.busy.set(false);
        if ([400, 404, 409].includes(error.status)) {
          this.error.set('The draft changed, a SKU is missing, a quantity is blank, or the supplier is archived. Refresh and review it.');
        } else {
          this.error.set('Could not confirm creation. You can safely retry this saved draft or refresh it.');
        }
      },
    });
  }

  deleteDraft(): void {
    const draft = this.detail();
    if (!draft || this.busy() || this.detailLoading() || this.stale() || draft.purchaseOrderId !== null) return;
    this.error.set(null);
    this.busy.set(true);
    this.actionRequest = this.drafts.delete(draft.id, draft.revision).subscribe({
      next: () => {
        this.busy.set(false);
        this.close();
        this.message.set('Saved draft discarded.');
        this.loadList();
      },
      error: () => {
        this.busy.set(false);
        this.stale.set(true);
        this.error.set('Could not confirm discard, or this draft changed. Close and reopen it before trying again.');
      },
    });
  }

  optionLabel(size: string | null, color: string | null): string {
    return [size, color].filter(Boolean).join(' / ') || 'Default';
  }
}
