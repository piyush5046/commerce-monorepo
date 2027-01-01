import { Component, computed, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { InventoryItem, InventoryPage, InventoryStatus } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { ReplenishmentDraftService } from '../services/replenishment-draft.service';
import { ReplenishmentSelection } from '../models/replenishment-draft.model';
import { PurchaseCostSuggestion } from '../models/purchase-order.model';
import { Supplier } from '../models/supplier.model';
import { SupplierPickerComponent } from './supplier-picker.component';
import { SavedReplenishmentDraftsComponent } from './saved-replenishment-drafts.component';
import { SupplierCostSuggestionComponent } from './supplier-cost-suggestion.component';
import { costValue, estimate, hasCosts, suggestionConflicts, validCosts } from './purchase-order-costs';

function isInventoryStatus(value: string): value is InventoryStatus {
  return ['all', 'out_of_stock', 'low_stock', 'in_stock', 'reorder'].includes(value);
}

@Component({
  selector: 'app-admin-inventory',
  standalone: true,
  imports: [RouterLink, SupplierPickerComponent, SavedReplenishmentDraftsComponent, SupplierCostSuggestionComponent],
  template: `
    <h2>Inventory management</h2>
    <p><a routerLink="/admin/inventory/history">View all movement history</a> ·
      <a routerLink="/admin/inventory/cycle-counts">Inventory cycle counts</a> ·
      <a routerLink="/admin/purchase-orders">Purchase orders</a></p>
    <p>Low stock means 1 to {{ threshold() }} units per SKU. Out-of-stock SKUs are listed separately.</p>
    <p>Reorder points are optional per SKU. Alerts are queued when stock reaches the point or below; email delivery must be enabled.</p>
    <p>Incoming quantities are unreceived units on open purchase orders, not available stock. Suggestions use an optional per-SKU target and may change.</p>
    <button type="button" (click)="showReplenishment()" [disabled]="saving()">View replenishment queue</button>
    <form (submit)="$event.preventDefault(); applyFilters(search.value, status.value, thresholdInput.valueAsNumber)">
      <label>Product name or SKU <input #search type="search" maxlength="100" /></label>
      <label>Availability
        <select #status [value]="selectedStatus()">
          <option value="all">All stock</option>
          <option value="out_of_stock">Out of stock</option>
          <option value="low_stock">Low stock</option>
          <option value="in_stock">In stock</option>
          <option value="reorder">Needs replenishment</option>
        </select>
      </label>
      <label>Low-stock threshold <input #thresholdInput type="number" min="1" max="2147483647" step="1" value="5" required /></label>
      <button type="submit" [disabled]="saving()">Apply filters</button>
    </form>
    @if (selectedStatus() === 'reorder') {
      <p>Replenishment queue: greatest shortage below the reorder point first.</p>
      <p>Select SKUs with an active preferred supplier to review grouped purchase orders.</p>
    }

    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (lastCreatedOrderId(); as orderId) {
      <p><a routerLink="/admin/purchase-orders" [queryParams]="{ orderId }">View purchase order #{{ orderId }}</a></p>
    }
    @if (showSavedDrafts()) {
      <app-saved-replenishment-drafts [reloadToken]="savedDraftsVersion()" [selections]="draft()" (orderCreated)="load()" />
    } @else {
      <button type="button" (click)="showSavedDrafts.set(true)">Show my saved drafts</button>
    }
    @if (draftGroups().length) {
      <h3>Review replenishment drafts</h3>
      <p>Unsaved drafts are kept only on this page. Stock, incoming quantities, and supplier preferences may have changed.
        Review each group before creating an order; orders are not sent to suppliers.</p>
      @for (group of draftGroups(); track group.supplier.id) {
        <section>
          <h4>{{ group.supplier.name }} (supplier #{{ group.supplier.id }})</h4>
          <label>Cost currency for {{ group.supplier.name }} (optional, e.g. USD)
            <input #groupCurrency maxlength="3" [value]="group.lines[0].costCurrency ?? ''"
              (input)="setDraftCurrency(group.supplier.id, groupCurrency.value)"
              [disabled]="saving() || groupUncertain(group.supplier.id)" />
          </label>
          <p>Optional estimates use a two-decimal currency and do not affect stock valuation or payments.</p>
          @for (line of group.lines; track line.item.id) {
            <p>{{ line.item.sku }} — {{ line.item.name }} / {{ optionLabel(line.item) }}
              <span> · Stock: {{ line.item.stockQuantity }} · Incoming: {{ line.item.incomingQuantity }}
                · Suggested: {{ line.item.suggestedOrderQuantity ?? 'not set' }}</span>
              <label>Order quantity for {{ line.item.sku }}
                <input #draftQuantity type="number" min="1" max="2147483647" step="1"
                  [value]="line.quantity ?? ''" (input)="setDraftQuantity(line.item.id, draftQuantity.valueAsNumber)"
                  [disabled]="saving() || groupUncertain(group.supplier.id)" />
              </label>
              <label>Unit cost for {{ line.item.sku }}
                <input #groupCost type="text" inputmode="decimal" [value]="line.unitCost ?? ''"
                  (input)="setDraftCost(line.item.id, groupCost.value)"
                  [disabled]="saving() || groupUncertain(group.supplier.id)" />
              </label>
              <app-supplier-cost-suggestion [supplierId]="group.supplier.id" [productId]="line.item.id"
                [sku]="line.item.sku" [currency]="group.lines[0].costCurrency ?? ''"
                [hasCosts]="hasCosts(group.lines)" [disabled]="saving() || groupUncertain(group.supplier.id)"
                (costSelected)="applySuggestedCost(group.supplier.id, line.item.id, $event)" />
              · Line estimate: {{ estimate([line]) ?? 'Incomplete' }}
              <button type="button" (click)="removeDraftLine(line.item.id)"
                [disabled]="saving() || groupUncertain(group.supplier.id)">Remove {{ line.item.sku }}</button>
            </p>
          }
          <p>Estimated total: {{ estimate(group.lines) ?? 'Incomplete' }} {{ (group.lines[0].costCurrency ?? '').toUpperCase() }}</p>
          @if (uncertainSuppliers().has(group.supplier.id)) {
            <p role="alert">Could not confirm whether this order was created.
              <a routerLink="/admin/purchase-orders" target="_blank" rel="noopener">Check purchase orders</a>
              before allowing another attempt.</p>
            <button type="button" (click)="allowRetry(group.supplier.id)" [disabled]="saving()">I checked orders; allow another attempt</button>
          }
          @if (uncertainSaves().has(group.supplier.id)) {
            <p role="alert">Could not confirm whether this draft was saved. Check your saved drafts before another attempt.</p>
            <button type="button" (click)="allowSaveRetry(group.supplier.id)" [disabled]="saving()">I checked saved drafts; allow another save</button>
          }
          <button type="button" (click)="saveDraft(group.supplier.id)"
            [disabled]="saving() || groupUncertain(group.supplier.id)">Save draft for {{ group.supplier.name }}</button>
          <button type="button" (click)="createSupplierOrder(group.supplier.id)"
            [disabled]="saving() || groupUncertain(group.supplier.id)">Create order for {{ group.supplier.name }}</button>
        </section>
      }
    }
    @if (loading()) {
      <p>Loading inventory...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading inventory</button>
    } @else if (inventory(); as page) {
      <table border="1" cellpadding="8">
        <thead><tr><th>Product</th><th>SKU</th><th>Option</th><th>Stock</th><th>Update stock</th><th>Reorder point</th><th>Incoming / target</th><th>Preferred supplier</th></tr></thead>
        <tbody>
          @for (item of page.items; track item.id) {
            <tr>
              <td><a [routerLink]="['/products', item.productId]">{{ item.name }}</a></td>
              <td>{{ item.sku }}</td>
              <td>{{ optionLabel(item) }}</td>
              <td>
                {{ item.stockQuantity }} ({{ stockLabel(item.stockQuantity) }})
                @if (item.reorderPoint !== null && item.stockQuantity <= item.reorderPoint) {
                  <br />At or below reorder point
                }
              </td>
              <td>
                <a routerLink="/admin/inventory/history" [queryParams]="{ productId: item.id }">History</a>
                · <a routerLink="/admin/purchase-orders" [queryParams]="{ sku: item.sku }">Order this SKU</a>
                <label>New quantity for {{ item.sku }}
                  <input #quantity type="number" min="0" max="2147483647" step="1" [value]="item.stockQuantity" [disabled]="saving()" />
                </label>
                <button type="button" (click)="update(item, quantity.valueAsNumber)" [disabled]="saving()">Save</button>
              </td>
              <td>
                <p>{{ item.reorderPoint === null ? 'Disabled' : 'Current: ' + item.reorderPoint }}</p>
                @if (selectedStatus() === 'reorder' && item.reorderPoint !== null) {
                  <p>{{ item.reorderPoint - item.stockQuantity }} below reorder point</p>
                }
                <label>Reorder point for {{ item.sku }}
                  <input #point type="number" min="0" max="2147483647" step="1"
                    [value]="item.reorderPoint ?? ''" [disabled]="saving()" />
                </label>
                <button type="button" (click)="saveReorderPoint(item, point.valueAsNumber)" [disabled]="saving()">Save reorder point</button>
                @if (item.reorderPoint !== null) {
                  <button type="button" (click)="saveReorderPoint(item, null)" [disabled]="saving()">Disable reorder point</button>
                }
              </td>
              <td>
                <p>Incoming: {{ item.incomingQuantity }}</p>
                <a routerLink="/admin/purchase-orders" [queryParams]="{ sku: item.sku, incomingProductId: item.id }">View incoming orders and dates</a>
                @if (item.suggestedOrderQuantity !== null) {
                  <p>Suggested order: {{ item.suggestedOrderQuantity }}</p>
                  @if (item.suggestedOrderQuantity === 0) { <p>Target covered by stock and incoming orders.</p> }
                } @else { <p>No target set.</p> }
                <label>Replenishment target for {{ item.sku }}
                  <input #target type="number" min="0" max="2147483647" step="1"
                    [value]="item.replenishmentTarget ?? ''" [disabled]="saving()" />
                </label>
                <button type="button" (click)="saveTarget(item, target.valueAsNumber)" [disabled]="saving()">Save target</button>
                @if (item.replenishmentTarget !== null) {
                  <button type="button" (click)="saveTarget(item, null)" [disabled]="saving()">Disable target</button>
                }
              </td>
              <td>
                @if (item.preferredSupplier; as supplier) {
                  <p>{{ supplier.name }} @if (!supplier.active) { (archived) }</p>
                  <button type="button" (click)="savePreferredSupplier(item, null)"
                    [disabled]="saving() || supplierRefreshRequired()">Clear preferred supplier</button>
                } @else { <p>None</p> }
                @if (editingSupplierId() === item.id) {
                  <app-supplier-picker [disabled]="saving() || supplierRefreshRequired()"
                    (selectedChange)="savePreferredSupplier(item, $event)" />
                  <button type="button" (click)="editingSupplierId.set(null)">Cancel supplier selection</button>
                } @else {
                  <button type="button" (click)="editingSupplierId.set(item.id)"
                    [disabled]="saving() || supplierRefreshRequired()">Choose preferred supplier</button>
                }
                @if (selectedStatus() === 'reorder') {
                  <label>
                    <input #draftCheck type="checkbox" [checked]="isDrafted(item.id)"
                      [disabled]="saving() || isDraftUncertain(item.id) || (!isDrafted(item.id) && (!item.preferredSupplier?.active || supplierRefreshRequired()))"
                      (change)="toggleDraft(item, draftCheck.checked); draftCheck.checked = isDrafted(item.id)" />
                    Add {{ item.sku }} to replenishment drafts
                  </label>
                  @if (!item.preferredSupplier?.active && !isDrafted(item.id)) {
                    <p>Choose an active preferred supplier to select this SKU.</p>
                  }
                }
              </td>
            </tr>
          } @empty {
            <tr><td colspan="8">No inventory matches these filters.</td></tr>
          }
        </tbody>
      </table>
      <p>{{ page.totalElements }} SKU(s) · Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0 || saving()">Previous</button>
      <button type="button" (click)="changePage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages || saving()">Next</button>
      <button type="button" (click)="load()" [disabled]="saving()">Refresh</button>
    }
  `,
})
export class AdminInventoryComponent implements OnInit, OnDestroy {
  private readonly products = inject(ProductService);
  private readonly purchaseOrders = inject(PurchaseOrderService);
  private readonly savedDrafts = inject(ReplenishmentDraftService);
  private request?: Subscription;
  private saveRequest?: Subscription;
  readonly selectedStatus = signal<InventoryStatus>('all');
  private query = '';
  private page = 0;
  readonly threshold = signal(5);
  readonly inventory = signal<InventoryPage | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly editingSupplierId = signal<number | null>(null);
  readonly supplierRefreshRequired = signal(false);
  readonly draft = signal<ReplenishmentSelection[]>([]);
  readonly uncertainSuppliers = signal<Set<number>>(new Set());
  readonly uncertainSaves = signal<Set<number>>(new Set());
  readonly showSavedDrafts = signal(false);
  readonly savedDraftsVersion = signal(0);
  readonly lastCreatedOrderId = signal<number | null>(null);
  readonly estimate = estimate;
  readonly draftGroups = computed(() => {
    const groups = new Map<number, { supplier: ReplenishmentSelection['supplier']; lines: ReplenishmentSelection[] }>();
    for (const line of this.draft()) {
      const group = groups.get(line.supplier.id);
      if (group) group.lines.push(line);
      else groups.set(line.supplier.id, { supplier: line.supplier, lines: [line] });
    }
    return [...groups.values()];
  });

  ngOnInit(): void { this.load(); }
  ngOnDestroy(): void { this.request?.unsubscribe(); this.saveRequest?.unsubscribe(); }

  applyFilters(query: string, status: string, threshold: number): void {
    if (!Number.isInteger(threshold) || threshold < 1 || threshold > 2147483647 ||
        !isInventoryStatus(status)) {
      this.error.set('Enter a valid low-stock threshold.');
      return;
    }
    this.query = query.trim();
    this.selectedStatus.set(status);
    this.threshold.set(threshold);
    this.page = 0;
    this.message.set(null);
    this.load();
  }

  changePage(page: number): void {
    this.page = page;
    this.load();
  }

  showReplenishment(): void {
    this.selectedStatus.set('reorder');
    this.page = 0;
    this.message.set(null);
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.editingSupplierId.set(null);
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.request = this.products.getInventory(this.selectedStatus(), this.threshold(), this.query, this.page).subscribe({
      next: (result) => {
        if (result.items.length === 0 && result.page > 0) {
          this.page = Math.max(0, result.totalPages - 1);
          this.load();
          return;
        }
        this.inventory.set(result);
        this.supplierRefreshRequired.set(false);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load inventory.');
      },
    });
  }

  update(item: InventoryItem, quantity: number): void {
    if (this.saving()) return;
    this.message.set(null);
    if (!Number.isInteger(quantity) || quantity < 0 || quantity > 2147483647) {
      this.error.set('Enter a whole stock quantity between 0 and 2147483647.');
      return;
    }
    this.error.set(null);
    this.saving.set(true);
    this.saveRequest = this.products.updateStock(item.id, item.stockQuantity, quantity).subscribe({
      next: () => {
        this.saving.set(false);
        this.message.set(`Stock updated for ${item.sku}.`);
        this.load();
      },
      error: (error) => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'Stock changed since loading. Refresh before updating it.'
          : 'Could not update stock.');
      },
    });
  }

  saveReorderPoint(item: InventoryItem, point: number | null): void {
    if (this.saving()) return;
    this.message.set(null);
    if (point !== null && (!Number.isInteger(point) || point < 0 || point > 2147483647)) {
      this.error.set('Enter a whole reorder point between 0 and 2147483647.');
      return;
    }
    this.error.set(null);
    this.saving.set(true);
    this.saveRequest = this.products.updateReorderPoint(item.id, item.reorderPoint, point).subscribe({
      next: () => {
        this.saving.set(false);
        this.message.set(point === null ? `Reorder point disabled for ${item.sku}.`
          : `Reorder point updated for ${item.sku}.`);
        this.load();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'Reorder point changed since loading. Refresh before updating it.'
          : 'Could not update the reorder point.');
      },
    });
  }

  saveTarget(item: InventoryItem, target: number | null): void {
    if (this.saving()) return;
    this.message.set(null);
    if (target !== null && (!Number.isInteger(target) || target < 0 || target > 2147483647)) {
      this.error.set('Enter a whole replenishment target between 0 and 2147483647.');
      return;
    }
    this.error.set(null);
    this.saving.set(true);
    this.saveRequest = this.products.updateReplenishmentTarget(item.id, item.replenishmentTarget, target).subscribe({
      next: () => {
        this.saving.set(false);
        this.message.set(target === null ? `Replenishment target disabled for ${item.sku}.`
          : `Replenishment target updated for ${item.sku}.`);
        this.load();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'Replenishment target changed since loading. Refresh before updating it.'
          : 'Could not update the replenishment target.');
      },
    });
  }

  savePreferredSupplier(item: InventoryItem, supplier: Supplier | null): void {
    if (this.saving() || this.supplierRefreshRequired()) return;
    this.message.set(null);
    this.error.set(null);
    this.saving.set(true);
    this.saveRequest = this.products.updatePreferredSupplier(item.id, item.preferredSupplier?.id ?? null, supplier?.id ?? null).subscribe({
      next: () => {
        this.saving.set(false);
        this.message.set(`Preferred supplier updated for ${item.sku}.`);
        this.load();
      },
      error: error => {
        this.saving.set(false);
        this.editingSupplierId.set(null);
        this.supplierRefreshRequired.set(true);
        this.error.set(error.status === 409
          ? 'The preferred supplier changed or was archived. Refresh inventory before trying again.'
          : 'Could not confirm the preferred supplier update. Refresh inventory before trying again.');
      },
    });
  }

  isDrafted(id: number): boolean {
    return this.draft().some(line => line.item.id === id);
  }

  isDraftUncertain(id: number): boolean {
    return this.draft().some(line => line.item.id === id && this.groupUncertain(line.supplier.id));
  }

  groupUncertain(supplierId: number): boolean {
    return this.uncertainSuppliers().has(supplierId) || this.uncertainSaves().has(supplierId);
  }

  toggleDraft(item: InventoryItem, selected: boolean): void {
    if (this.saving()) return;
    if (!selected) {
      this.removeDraftLine(item.id);
      return;
    }
    const supplier = item.preferredSupplier;
    if (!supplier?.active || this.supplierRefreshRequired() || this.isDrafted(item.id)) return;
    if (this.draft().filter(line => line.supplier.id === supplier.id).length >= 50) {
      this.error.set('Each purchase order can contain at most 50 SKUs. Create or remove items before adding more for this supplier.');
      return;
    }
    this.error.set(null);
    this.draft.update(lines => [...lines, {
      item, supplier: { id: supplier.id, name: supplier.name },
      quantity: item.suggestedOrderQuantity !== null && item.suggestedOrderQuantity > 0
        ? item.suggestedOrderQuantity : null,
      unitCost: '', costCurrency: lines.find(line => line.supplier.id === supplier.id)?.costCurrency ?? '',
    }]);
  }

  removeDraftLine(id: number): void {
    if (!this.saving() && !this.isDraftUncertain(id)) this.draft.update(lines => lines.filter(line => line.item.id !== id));
  }

  setDraftQuantity(id: number, quantity: number): void {
    if (this.saving() || this.isDraftUncertain(id)) return;
    this.draft.update(lines => lines.map(line => line.item.id === id
      ? { ...line, quantity: Number.isNaN(quantity) ? null : quantity } : line));
  }

  setDraftCost(id: number, unitCost: string): void {
    if (this.saving() || this.isDraftUncertain(id)) return;
    this.draft.update(lines => lines.map(line => line.item.id === id ? { ...line, unitCost } : line));
  }

  readonly hasCosts = hasCosts;

  applySuggestedCost(supplierId: number, productId: number, cost: PurchaseCostSuggestion): void {
    if (this.saving() || this.groupUncertain(supplierId)) return;
    const lines = this.draft().filter(line => line.supplier.id === supplierId);
    if (!lines.some(line => line.item.id === productId)
      || suggestionConflicts(lines[0].costCurrency ?? '', hasCosts(lines), cost.currency)) return;
    if (!costValue(lines[0].costCurrency)) this.setDraftCurrency(supplierId, cost.currency);
    this.setDraftCost(productId, cost.unitCost);
  }

  setDraftCurrency(supplierId: number, costCurrency: string): void {
    if (this.saving() || this.groupUncertain(supplierId)) return;
    this.draft.update(lines => lines.map(line => line.supplier.id === supplierId ? { ...line, costCurrency } : line));
  }

  allowRetry(supplierId: number): void {
    if (this.saving()) return;
    this.uncertainSuppliers.update(current => {
      const next = new Set(current);
      next.delete(supplierId);
      return next;
    });
    this.error.set(null);
  }

  allowSaveRetry(supplierId: number): void {
    if (this.saving()) return;
    this.uncertainSaves.update(current => {
      const next = new Set(current);
      next.delete(supplierId);
      return next;
    });
    this.error.set(null);
  }

  saveDraft(supplierId: number): void {
    if (this.saving() || this.groupUncertain(supplierId)) return;
    const group = this.draftGroups().find(candidate => candidate.supplier.id === supplierId);
    if (!group) return;
    const currency = group.lines[0].costCurrency ?? '';
    if (!validCosts(currency, group.lines)) {
      this.error.set('Enter a three-letter currency and valid nonnegative unit costs with at most two decimal places.');
      return;
    }
    const lines: { productId: number; quantity: number | null; unitCost: string | null }[] = [];
    for (const line of group.lines) {
      if (line.quantity !== null && (!Number.isInteger(line.quantity) || line.quantity < 1 || line.quantity > 2147483647)) {
        this.error.set('Enter a positive whole quantity or leave it blank for each SKU.');
        return;
      }
      lines.push({ productId: line.item.id, quantity: line.quantity, unitCost: costValue(line.unitCost) });
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.saveRequest = this.savedDrafts.create(supplierId, lines, costValue(currency)?.toUpperCase() ?? null).subscribe({
      next: saved => {
        this.saving.set(false);
        this.draft.update(current => current.filter(line => line.supplier.id !== supplierId));
        this.showSavedDrafts.set(true);
        this.savedDraftsVersion.update(value => value + 1);
        this.message.set(`Draft #${saved.id} saved.`);
      },
      error: error => {
        this.saving.set(false);
        if ([400, 401, 403, 404, 409, 422].includes(error.status)) {
          this.error.set('The draft was rejected. Check the supplier, SKUs, currency and unit costs before trying again.');
        } else {
          this.uncertainSaves.update(current => new Set(current).add(supplierId));
          this.showSavedDrafts.set(true);
          this.savedDraftsVersion.update(value => value + 1);
          this.error.set('Could not confirm the draft was saved. Check your saved drafts before trying again.');
        }
      },
    });
  }

  createSupplierOrder(supplierId: number): void {
    if (this.saving() || this.groupUncertain(supplierId)) return;
    const group = this.draftGroups().find(candidate => candidate.supplier.id === supplierId);
    if (!group) return;
    const currency = group.lines[0].costCurrency ?? '';
    if (!validCosts(currency, group.lines)) {
      this.error.set('Enter a three-letter currency and valid nonnegative unit costs with at most two decimal places.');
      return;
    }
    const lines: { productId: number; quantity: number; unitCost: string | null }[] = [];
    for (const line of group.lines) {
      const quantity = line.quantity;
      if (quantity === null || !Number.isInteger(quantity) || quantity < 1 || quantity > 2147483647) {
        this.error.set('Enter a positive whole quantity up to 2147483647 for each SKU in this group.');
        return;
      }
      lines.push({ productId: line.item.id, quantity, unitCost: costValue(line.unitCost) });
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.saveRequest = this.purchaseOrders.create(null, lines, null, supplierId, costValue(currency)?.toUpperCase() ?? null).subscribe({
      next: order => {
        this.saving.set(false);
        this.draft.update(current => current.filter(line => line.supplier.id !== supplierId));
        this.lastCreatedOrderId.set(order.id);
        this.message.set(`Purchase order #${order.id} created. It has not been sent to the supplier.`);
        this.load();
      },
      error: error => {
        this.saving.set(false);
        if ([400, 401, 403, 404, 409, 422].includes(error.status)) {
          this.error.set(error.status === 409
            ? 'The supplier is archived. Remove these draft items, update their preferences, and select them again.'
            : 'The purchase order was rejected. Check the supplier, SKUs, currency and unit costs before trying again.');
        } else {
          this.uncertainSuppliers.update(current => new Set(current).add(supplierId));
          this.error.set('Could not confirm purchase order creation. Check purchase orders before trying again.');
        }
      },
    });
  }

  optionLabel(item: InventoryItem): string {
    return [item.size, item.color].filter(Boolean).join(' / ') || 'Default';
  }

  stockLabel(stock: number): string {
    return stock === 0 ? 'Out of stock' : stock <= this.threshold() ? 'Low stock' : 'In stock';
  }
}
