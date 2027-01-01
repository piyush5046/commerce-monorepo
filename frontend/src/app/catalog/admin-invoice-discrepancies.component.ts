import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PurchaseInvoiceDiscrepancy, PurchaseInvoiceDiscrepancyFilter, PurchasePage } from '../models/purchase-order.model';
import { PurchaseOrderService } from '../services/purchase-order.service';

@Component({
  selector: 'app-admin-invoice-discrepancies',
  standalone: true,
  imports: [RouterLink],
  template: `
    <h2>Invoice discrepancy queue</h2>
    <p><a routerLink="/admin/purchase-orders">Back to purchase orders</a></p>
    <p>Live totals include active invoices across all purchase order statuses. Each row represents one order line.</p>
    <p>Uninvoiced receipts are not automatically discrepancies. Estimates are informational; this queue does not change stock or make payments. No currency conversion is performed.</p>
    <div aria-label="Discrepancy filters">
      <button type="button" (click)="selectFilter('all')" [attr.aria-pressed]="filter() === 'all'">All</button>
      <button type="button" (click)="selectFilter('quantity')" [attr.aria-pressed]="filter() === 'quantity'">Quantity</button>
      <button type="button" (click)="selectFilter('price')" [attr.aria-pressed]="filter() === 'price'">Price</button>
      <button type="button" (click)="selectFilter('unknown')" [attr.aria-pressed]="filter() === 'unknown'">Unknown estimate</button>
      <button type="button" (click)="selectFilter('currency')" [attr.aria-pressed]="filter() === 'currency'">Currency mismatch</button>
    </div>
    @if (loading()) {
      <p>Loading discrepancies...</p>
    } @else if (loadFailed()) {
      <p role="alert">Could not load invoice discrepancies. <button type="button" (click)="load()">Retry</button></p>
    } @else if (results(); as result) {
      <table border="1" cellpadding="6">
        <thead><tr><th>Order / supplier</th><th>SKU / product</th><th>Quantities</th>
          <th>Unit costs</th><th>Discrepancies</th></tr></thead>
        <tbody>
          @for (line of result.items; track line.orderLineId) {
            <tr>
              <td><a routerLink="/admin/purchase-orders" [queryParams]="{ orderId: line.orderId }">Order #{{ line.orderId }}</a>
                <br />{{ line.supplier }} · {{ line.orderStatus }}</td>
              <td>{{ line.sku }} · {{ line.productName }}
                @if (line.size || line.color) { <br />{{ line.size || '—' }} / {{ line.color || '—' }} }</td>
              <td>Ordered: {{ line.orderedQuantity }}<br />Received: {{ line.receivedQuantity }}
                <br />Invoiced: {{ line.invoicedQuantity }}</td>
              <td>Estimate: @if (line.estimatedUnitCost !== null && line.estimateCurrency !== null) {
                  {{ line.estimatedUnitCost }} {{ line.estimateCurrency }}
                } @else { Unknown }
                <br />Comparable invoices: @if (line.minComparableUnitCost !== null) {
                  {{ line.minComparableUnitCost }}–{{ line.maxComparableUnitCost }} {{ line.estimateCurrency }}
                } @else { None }</td>
              <td>
                @if (line.exceedsReceived) { <div>Invoiced exceeds received</div> }
                @if (line.exceedsOrdered) { <div>Invoiced exceeds ordered</div> }
                @if (line.belowEstimate) { <div>Below estimate</div> }
                @if (line.aboveEstimate) { <div>Above estimate</div> }
                @if (line.unknownEstimate) { <div>Unknown estimate</div> }
                @if (line.currencyMismatch) { <div>Currency mismatch</div> }
              </td>
            </tr>
          } @empty { <tr><td colspan="5">No discrepancies on this page.</td></tr> }
        </tbody>
      </table>
      <p>{{ result.totalElements }} line(s) · Page {{ result.totalPages ? result.page + 1 : 0 }} of {{ result.totalPages }}</p>
      <button type="button" (click)="changePage(result.page - 1)" [disabled]="result.page === 0">Previous</button>
      <button type="button" (click)="changePage(result.page + 1)" [disabled]="result.page + 1 >= result.totalPages">Next</button>
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminInvoiceDiscrepanciesComponent implements OnInit, OnDestroy {
  private readonly orders = inject(PurchaseOrderService);
  private request?: Subscription;
  private page = 0;
  readonly filter = signal<PurchaseInvoiceDiscrepancyFilter>('all');
  readonly results = signal<PurchasePage<PurchaseInvoiceDiscrepancy> | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);

  ngOnInit(): void { this.load(); }
  ngOnDestroy(): void { this.request?.unsubscribe(); }

  selectFilter(type: PurchaseInvoiceDiscrepancyFilter): void {
    this.filter.set(type);
    this.page = 0;
    this.load();
  }

  changePage(page: number): void {
    this.page = page;
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.request = this.orders.invoiceDiscrepancies(this.page, this.filter()).subscribe({
      next: result => {
        this.results.set(result);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
      },
    });
  }
}
