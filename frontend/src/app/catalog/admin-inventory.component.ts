import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { InventoryItem, InventoryPage, InventoryStatus } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { Supplier } from '../models/supplier.model';
import { SupplierPickerComponent } from './supplier-picker.component';

function isInventoryStatus(value: string): value is InventoryStatus {
  return ['all', 'out_of_stock', 'low_stock', 'in_stock', 'reorder'].includes(value);
}

@Component({
  selector: 'app-admin-inventory',
  standalone: true,
  imports: [RouterLink, SupplierPickerComponent],
  template: `
    <h2>Inventory management</h2>
    <p><a routerLink="/admin/inventory/history">View all movement history</a> ·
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
    }

    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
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

  optionLabel(item: InventoryItem): string {
    return [item.size, item.color].filter(Boolean).join(' / ') || 'Default';
  }

  stockLabel(stock: number): string {
    return stock === 0 ? 'Out of stock' : stock <= this.threshold() ? 'Low stock' : 'In stock';
  }
}
