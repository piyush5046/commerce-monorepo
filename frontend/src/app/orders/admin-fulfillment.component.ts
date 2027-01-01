import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize, Subscription } from 'rxjs';
import {
  AdminFulfillmentService, FulfillmentItem, FulfillmentOrder, FulfillmentQueue,
} from '../services/admin-fulfillment.service';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-admin-fulfillment',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <section class="fulfillment-queue">
      <h2>Picking and packing queue</h2>
      <p>Paid, confirmed orders, oldest first. Checklist progress is shared with other administrators.</p>
      <p class="screen-only">Packing checks are optional and do not change stock or ship an order.
        Refresh before packing; an order may have been cancelled or shipped elsewhere.</p>
      @if (error()) { <p class="screen-only" role="alert">{{ error() }}</p> }
      @if (message()) { <p class="screen-only" role="status">{{ message() }}</p> }
      <div class="screen-only">
        <button type="button" (click)="load()" [disabled]="loading() || busy()">Refresh queue</button>
        <button type="button" (click)="print()" [disabled]="loading() || busy() || !result()?.orders?.length">
          Print pick list (this page)
        </button>
        <a routerLink="/admin/orders">Admin orders</a>
      </div>
      @if (loading()) {
        <p>Loading fulfillment queue...</p>
      } @else if (loadFailed()) {
        <p role="alert">Could not load the fulfillment queue.</p>
        <button class="screen-only" type="button" (click)="load()">Retry</button>
      } @else if (result(); as page) {
        <p>{{ page.totalElements }} eligible orders. Pick list covers this page only.</p>
        @for (order of page.orders; track order.id) {
          <article>
            <h3>{{ order.orderNumber }}</h3>
            <p>Ordered {{ order.createdAt | date:'medium' }} · Shipping: {{ order.shippingOptionCode }}</p>
            <ul>
              @for (item of order.items; track item.id) {
                <li>
                  <label>
                    <input class="screen-only" type="checkbox" [checked]="item.packed" [disabled]="busy()"
                      [attr.aria-label]="'Packed ' + item.sku + ' for order ' + order.orderNumber"
                      (change)="updateItem(order, item, $event)" />
                    <span class="print-only">{{ item.packed ? '[x]' : '[ ]' }}</span>
                    {{ item.productName }} ({{ item.sku }})
                    @if (item.variantSize) { · Size: {{ item.variantSize }} }
                    @if (item.variantColor) { · Color: {{ item.variantColor }} }
                    × {{ item.quantity }}
                  </label>
                </li>
              }
            </ul>
            <p>{{ packedCount(order) }} of {{ order.items.length }} lines packed</p>
            <div class="screen-only">
              <label>Carrier <input #carrier maxlength="80" autocomplete="organization"
                (input)="clearFeedback()" /></label>
              <label>Tracking number <input #tracking maxlength="120" autocomplete="off"
                (input)="clearFeedback()" /></label>
              <button type="button" [disabled]="busy() || !carrier.value.trim() || !tracking.value.trim()"
                (click)="ship(order, carrier.value, tracking.value)">Mark shipped</button>
              @if (packedCount(order) !== order.items.length) {
                <small>Checklist is incomplete; shipping remains available.</small>
              }
            </div>
          </article>
        } @empty {
          <p>No paid, confirmed orders are waiting for fulfillment.</p>
        }
        <div class="screen-only">
          <button type="button" [disabled]="busy() || page.page === 0" (click)="changePage(page.page - 1)">
            Previous
          </button>
          <span>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</span>
          <button type="button" [disabled]="busy() || page.page + 1 >= page.totalPages"
            (click)="changePage(page.page + 1)">Next</button>
        </div>
      }
    </section>
  `,
  styles: [`
    article { border-bottom: 1px solid #ccc; padding: 0.5rem 0; break-inside: avoid; }
    .print-only { display: none; }
    @media print {
      .screen-only { display: none !important; }
      .print-only { display: inline; }
    }
  `],
})
export class AdminFulfillmentComponent implements OnInit {
  private readonly fulfillment = inject(AdminFulfillmentService);
  private readonly orders = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;
  private page = 0;
  readonly result = signal<FulfillmentQueue | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.request = this.fulfillment.list(this.page).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        if (!result.orders.length && result.page > 0) {
          this.page = Math.max(0, result.totalPages - 1);
          this.load();
          return;
        }
        this.result.set(result);
        this.loading.set(false);
      },
      error: () => {
        this.result.set(null);
        this.loading.set(false);
        this.loadFailed.set(true);
      },
    });
  }

  changePage(page: number): void {
    const result = this.result();
    if (!result || page < 0 || page >= result.totalPages || this.busy()) return;
    this.page = page;
    this.clearFeedback();
    this.load();
  }

  updateItem(order: FulfillmentOrder, item: FulfillmentItem, event: Event): void {
    if (!(event.currentTarget instanceof HTMLInputElement) || this.busy()) return;
    const checkbox = event.currentTarget;
    const packed = checkbox.checked;
    checkbox.checked = item.packed;
    this.clearFeedback();
    this.busy.set(true);
    this.fulfillment.updateItem(order.id, item, packed).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: updated => {
        this.result.update(page => page ? {
          ...page, orders: page.orders.map(current => current.id === updated.id ? updated : current),
        } : null);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not save packing progress. Refresh before retrying.');
        if (error.status === 409 || error.status === 404) this.load();
      },
    });
  }

  ship(order: FulfillmentOrder, carrier: string, tracking: string): void {
    if (this.busy() || !carrier.trim() || !tracking.trim()) return;
    this.clearFeedback();
    this.busy.set(true);
    this.orders.updateOrderStatus(order.id, 'SHIPPED', carrier.trim(), tracking.trim()).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: () => {
        this.message.set(`Order ${order.orderNumber} marked shipped.`);
        this.load();
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not confirm shipment. Refresh before retrying.');
        this.load();
      },
    });
  }

  packedCount(order: FulfillmentOrder): number {
    return order.items.filter(item => item.packed).length;
  }

  clearFeedback(): void {
    this.error.set(null);
    this.message.set(null);
  }

  print(): void {
    window.print();
  }
}
