import { DatePipe } from '@angular/common';
import { Component, EventEmitter, inject, Input, OnChanges, OnDestroy, Output, signal, SimpleChanges } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PurchaseCostSuggestion, PurchasePage } from '../models/purchase-order.model';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { suggestionConflicts } from './purchase-order-costs';

@Component({
  selector: 'app-supplier-cost-suggestion',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <button type="button" (click)="load()" [disabled]="disabled || loading()">Check previous cost for {{ sku }}</button>
    @if (loading()) { <span> Loading previous cost...</span> }
    @if (failed()) { <span role="alert"> Could not load the previous cost. Try again.</span> }
    @if (checked() && !suggestion()) { <span> No previous cost for this supplier and SKU.</span> }
    @if (suggestion(); as cost) {
      <span> Previous cost: {{ cost.currency }} {{ cost.unitCost }}, recorded
        {{ cost.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC
        on <a routerLink="/admin/purchase-orders" [queryParams]="{ orderId: cost.orderId }"
          target="_blank" rel="noopener">order #{{ cost.orderId }}</a>
        ({{ cost.status }}). This is a historical estimate, not a current supplier quote.
      </span>
      @if (conflict(cost)) {
        <span> Set a matching currency before using this cost; existing costs are not converted.</span>
      } @else {
        <button type="button" (click)="apply(cost)" [disabled]="disabled">Use previous cost for {{ sku }}</button>
      }
    }
    <button type="button" (click)="toggleHistory()" [disabled]="disabled">
      {{ historyVisible() ? 'Hide cost history for ' + sku : 'View cost history for ' + sku }}
    </button>
    @if (historyVisible()) {
      <br /><span>Historical estimates, not current supplier quotes. Costs in different currencies are not converted.</span>
      @if (historyLoading()) {
        <span> Loading cost history...</span>
      } @else if (historyFailed()) {
        <span role="alert"> Could not load cost history.
          <button type="button" (click)="loadHistory(historyRequestedPage())" [disabled]="disabled">Retry</button>
        </span>
      } @else if (history(); as result) {
        @for (entry of result.items; track entry.orderId) {
          <br /><span>{{ entry.currency }} {{ entry.unitCost }} —
            {{ entry.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC —
            <a routerLink="/admin/purchase-orders" [queryParams]="{ orderId: entry.orderId }"
              target="_blank" rel="noopener">order #{{ entry.orderId }}</a>
            ({{ entry.status }})
          </span>
        } @empty { <span> No cost history for this supplier and SKU.</span> }
        <br /><span>Page {{ result.totalPages ? result.page + 1 : 0 }} of {{ result.totalPages }}</span>
        <button type="button" (click)="loadHistory(result.page - 1)"
          [disabled]="disabled || result.page === 0">Previous costs</button>
        <button type="button" (click)="loadHistory(result.page + 1)"
          [disabled]="disabled || result.page + 1 >= result.totalPages">Next costs</button>
      }
    }
  `,
})
export class SupplierCostSuggestionComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) supplierId!: number;
  @Input({ required: true }) productId!: number;
  @Input({ required: true }) sku!: string;
  @Input() currency = '';
  @Input() hasCosts = false;
  @Input() disabled = false;
  @Output() costSelected = new EventEmitter<PurchaseCostSuggestion>();

  private readonly orders = inject(PurchaseOrderService);
  private request?: Subscription;
  private historyRequest?: Subscription;
  readonly loading = signal(false);
  readonly failed = signal(false);
  readonly checked = signal(false);
  readonly suggestion = signal<PurchaseCostSuggestion | null>(null);
  readonly historyVisible = signal(false);
  readonly historyLoading = signal(false);
  readonly historyFailed = signal(false);
  readonly historyRequestedPage = signal(0);
  readonly history = signal<PurchasePage<PurchaseCostSuggestion> | null>(null);

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['supplierId'] || changes['productId']) {
      this.request?.unsubscribe();
      this.loading.set(false);
      this.failed.set(false);
      this.checked.set(false);
      this.suggestion.set(null);
      this.historyRequest?.unsubscribe();
      this.historyVisible.set(false);
      this.historyLoading.set(false);
      this.historyFailed.set(false);
      this.history.set(null);
    }
  }

  ngOnDestroy(): void {
    this.request?.unsubscribe();
    this.historyRequest?.unsubscribe();
  }

  toggleHistory(): void {
    if (this.disabled) return;
    if (this.historyVisible()) {
      this.historyRequest?.unsubscribe();
      this.historyVisible.set(false);
      this.historyLoading.set(false);
      this.history.set(null);
      this.historyFailed.set(false);
    } else {
      this.historyVisible.set(true);
      this.loadHistory(0);
    }
  }

  loadHistory(page: number): void {
    if (this.disabled || page < 0 || !this.historyVisible()) return;
    this.historyRequest?.unsubscribe();
    this.historyRequestedPage.set(page);
    this.historyLoading.set(true);
    this.historyFailed.set(false);
    this.history.set(null);
    this.historyRequest = this.orders.costHistory(this.supplierId, this.productId, page).subscribe({
      next: result => { this.history.set(result); this.historyLoading.set(false); },
      error: () => { this.historyFailed.set(true); this.historyLoading.set(false); },
    });
  }

  load(): void {
    if (this.disabled || this.loading()) return;
    this.request?.unsubscribe();
    this.loading.set(true);
    this.checked.set(false);
    this.failed.set(false);
    this.suggestion.set(null);
    this.request = this.orders.costSuggestion(this.supplierId, this.productId).subscribe({
      next: result => {
        this.suggestion.set(result.suggestion);
        this.checked.set(true);
        this.loading.set(false);
      },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }

  conflict(cost: PurchaseCostSuggestion): boolean {
    return suggestionConflicts(this.currency, this.hasCosts, cost.currency);
  }

  apply(cost: PurchaseCostSuggestion): void {
    if (!this.disabled && this.suggestion() === cost && !this.conflict(cost)) this.costSelected.emit(cost);
  }
}
