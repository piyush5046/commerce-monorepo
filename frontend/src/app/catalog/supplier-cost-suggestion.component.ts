import { DatePipe } from '@angular/common';
import { Component, EventEmitter, inject, Input, OnChanges, OnDestroy, Output, signal, SimpleChanges } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PurchaseCostSuggestion } from '../models/purchase-order.model';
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
        on <a routerLink="/admin/purchase-orders" [queryParams]="{ orderId: cost.orderId }">order #{{ cost.orderId }}</a>
        ({{ cost.status }}). This is a historical estimate, not a current supplier quote.
      </span>
      @if (conflict(cost)) {
        <span> Set a matching currency before using this cost; existing costs are not converted.</span>
      } @else {
        <button type="button" (click)="apply(cost)" [disabled]="disabled">Use previous cost for {{ sku }}</button>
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
  readonly loading = signal(false);
  readonly failed = signal(false);
  readonly checked = signal(false);
  readonly suggestion = signal<PurchaseCostSuggestion | null>(null);

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['supplierId'] || changes['productId']) {
      this.request?.unsubscribe();
      this.loading.set(false);
      this.failed.set(false);
      this.checked.set(false);
      this.suggestion.set(null);
    }
  }

  ngOnDestroy(): void { this.request?.unsubscribe(); }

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
