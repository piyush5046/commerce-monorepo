import { DatePipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { InventoryMovementPage, InventoryMovementReason } from '../models/product.model';
import { ProductService } from '../services/product.service';

@Component({
  selector: 'app-admin-inventory-history',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <h2>Inventory movement history</h2>
    <p>Changes recorded since this feature was enabled. Older stock changes are not available.</p>
    <p><a routerLink="/admin/inventory">Back to inventory</a>
      @if (productId !== null) { · <a routerLink="/admin/inventory/history">View all movements</a> }
    </p>
    @if (productId !== null) { <p>SKU record ID: {{ productId }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (loading()) {
      <p>Loading movements...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading movements</button>
    } @else if (history(); as result) {
      <table border="1" cellpadding="8">
        <thead><tr><th>Time (UTC)</th><th>Product / SKU</th><th>Change</th><th>Stock</th>
          <th>Reason</th><th>Order</th><th>Actor</th></tr></thead>
        <tbody>
          @for (movement of result.items; track movement.id) {
            <tr>
              <td>{{ movement.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td>
              <td>{{ movement.productName }} / {{ movement.sku }}</td>
              <td>{{ movement.change > 0 ? '+' : '' }}{{ movement.change }}</td>
              <td>{{ movement.previousStock }} → {{ movement.newStock }}</td>
              <td>{{ reasonLabel(movement.reason) }}</td>
              <td>
                @if (movement.purchaseOrderId !== null) {
                  <a routerLink="/admin/purchase-orders" [queryParams]="{ orderId: movement.purchaseOrderId }">
                    Purchase order #{{ movement.purchaseOrderId }}
                  </a>
                  @if (movement.purchaseOrderReceiptId !== null) { · Receipt #{{ movement.purchaseOrderReceiptId }} }
                } @else if (movement.cycleCountId !== null) {
                  <a routerLink="/admin/inventory/cycle-counts" [queryParams]="{ countId: movement.cycleCountId }">
                    Cycle count #{{ movement.cycleCountId }}
                  </a>
                } @else { {{ movement.orderNumber || '—' }} }
              </td>
              <td>{{ movement.actor || 'System' }}</td>
            </tr>
          } @empty {
            <tr><td colspan="7">No movements recorded.</td></tr>
          }
        </tbody>
      </table>
      <p>{{ result.totalElements }} movement(s) · Page {{ result.totalPages ? result.page + 1 : 0 }} of {{ result.totalPages }}</p>
      <button type="button" (click)="changePage(result.page - 1)" [disabled]="result.page === 0">Previous</button>
      <button type="button" (click)="changePage(result.page + 1)" [disabled]="result.page + 1 >= result.totalPages">Next</button>
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminInventoryHistoryComponent implements OnInit, OnDestroy {
  private readonly products = inject(ProductService);
  private readonly route = inject(ActivatedRoute);
  private routeSubscription?: Subscription;
  private request?: Subscription;
  productId: number | null = null;
  private page = 0;
  readonly history = signal<InventoryMovementPage | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.routeSubscription = this.route.queryParamMap.subscribe(params => {
      const value = params.get('productId');
      if (value !== null && (!/^[1-9]\d*$/.test(value) || !Number.isSafeInteger(Number(value)))) {
        this.request?.unsubscribe();
        this.productId = null;
        this.loading.set(false);
        this.loadFailed.set(false);
        this.history.set(null);
        this.error.set('Invalid SKU record ID.');
        return;
      }
      this.productId = value === null ? null : Number(value);
      this.page = 0;
      this.load();
    });
  }

  ngOnDestroy(): void { this.routeSubscription?.unsubscribe(); this.request?.unsubscribe(); }

  changePage(page: number): void {
    this.page = page;
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.request = this.products.getInventoryMovements(this.productId, this.page).subscribe({
      next: result => {
        this.history.set(result);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load inventory movements.');
      },
    });
  }

  reasonLabel(reason: InventoryMovementReason): string {
    return {
      INITIAL_STOCK: 'Initial stock',
      ADMIN_ADJUSTMENT: 'Admin adjustment',
      ORDER_PLACED: 'Order placed',
      ORDER_CANCELLED: 'Order cancelled',
      RETURN_RECEIVED: 'Return received',
      RETURN_EXCHANGE: 'Exchange reserved',
      PURCHASE_RECEIVED: 'Purchase received',
      PURCHASE_RECEIPT_REVERSED: 'Purchase receipt reversed',
      CYCLE_COUNT: 'Cycle count',
    }[reason];
  }
}
