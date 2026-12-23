import { DatePipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderResponse, ReturnRequestResponse } from '../models/order.model';
import { OrderService, OrderStatus } from '../services/order.service';
import { RouterLink } from '@angular/router';
import { OrderActivityComponent } from './order-activity.component';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';
import { OrderSearchControlsComponent } from './order-search-controls.component';
import { OrderSearchStore } from './order-search.store';

@Component({
  selector: 'app-admin-orders',
  standalone: true,
  imports: [
    MoneyPipe, DatePipe, RouterLink, OrderActivityComponent, ShipmentTrackingTimelineComponent,
    OrderSearchControlsComponent,
  ],
  providers: [OrderSearchStore],
  template: `
    <h2>Admin Order Management</h2>
    <app-order-search-controls />
    @if (auth.isAdmin()) {
      <button type="button" (click)="exportOrders()"
        [disabled]="exporting() || search.loading() || search.loadFailed() || !!search.error() || !search.result()">
        {{ exporting() ? 'Exporting...' : 'Export applied filters' }}
      </button>
      @if (exportError()) { <p role="alert">{{ exportError() }}</p> }
    }

    @if (error()) {
      <p style="color: red">{{ error() }}</p>
    }

    @if (search.result(); as page) {
    @if (!search.loading() && !search.loadFailed()) {
    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>Order #</th>
          <th>Status</th>
          <th>Payment</th>
          <th>Shipment</th>
          <th>Total</th>
          <th>Created</th>
          <th>Items</th>
          <th>Update status</th>
          <th>Returns</th>
        </tr>
      </thead>
      <tbody>
        @for (order of page.orders; track order.id) {
          <tr>
            <td>
              {{ order.orderNumber }}<br /><a [routerLink]="['/orders', order.id, 'receipt']">Receipt</a>
              <button type="button" [attr.aria-expanded]="activityOrderId() === order.id"
                (click)="toggleActivity(order.id)">Activity</button>
              @if (activityOrderId() === order.id) {
                <app-order-activity [orderId]="order.id" [showActor]="true" />
              }
            </td>
            <td>{{ order.status }}</td>
            <td>{{ order.paymentStatus ?? 'NOT PAID' }}</td>
            <td>
              @if (order.carrier && order.trackingNumber) {
                {{ order.carrier }}<br />
                Tracking: {{ order.trackingNumber }}
                @if (order.trackingUrl) {
                  · <a [href]="order.trackingUrl" target="_blank" rel="noopener noreferrer">Track shipment</a>
                }
                @if (order.estimatedDeliveryAt) {
                  <br />Estimated delivery {{ order.estimatedDeliveryAt | date:'medium' }}
                }
                @if (order.shippedAt) {
                  <br />Shipped {{ order.shippedAt | date:'short' }}
                }
                @if (order.deliveredAt) {
                  <br />Delivered {{ order.deliveredAt | date:'short' }}
                }
                <br />
                <button type="button" [attr.aria-expanded]="shipmentTimelineOrderId() === order.id"
                  (click)="toggleShipmentTimeline(order.id)">Shipment updates</button>
                @if (shipmentTimelineOrderId() === order.id) {
                  <app-shipment-tracking-timeline [orderId]="order.id" />
                }
              } @else {
                Not shipped
              }
            </td>
            <td>
              Subtotal: {{ order.subtotalAmount | money:order.currency }}<br />
              @if (order.couponCode) {
                {{ order.couponCode }}: −{{ order.discountAmount | money:order.currency }}<br />
              }
              Shipping: {{ order.shippingAmount | money:order.currency }}<br />
              Tax: {{ order.taxAmount | money:order.currency }}<br />
              Total: {{ order.totalAmount | money:order.currency }}
              @if (order.currency === null) {
                <details>
                  <summary>Reconcile unknown currency</summary>
                  <p>Verify this order and every related payment and refund against reliable records before continuing. This cannot be undone.</p>
                  <label>Currency code <input #currencyCode maxlength="3" /></label>
                  <label>Evidence <textarea #evidence maxlength="500"></textarea></label>
                  <label><input #verified type="checkbox" /> I verified the order and all related payments and refunds.</label>
                  <button type="button" [disabled]="reconciling() || !verified.checked || !currencyCode.value.trim() || !evidence.value.trim()"
                    (click)="reconcile(order.id, currencyCode.value, evidence.value)">Confirm currency</button>
                </details>
              }
            </td>
            <td>{{ order.createdAt | date:'short' }}</td>
            <td>
              @for (item of order.items; track item.id) {
                {{ item.productNameSnapshot }} ({{ item.skuSnapshot }})
                @if (item.variantSizeSnapshot) { Size: {{ item.variantSizeSnapshot }} }
                @if (item.variantColorSnapshot) { Color: {{ item.variantColorSnapshot }} }
                × {{ item.quantity }}<br />
              }
            </td>
            <td>
              @if (order.status === 'CONFIRMED') {
                @if (order.paymentStatus === 'SUCCEEDED') {
                  <label>
                    Carrier
                    <input #carrier maxlength="80" autocomplete="organization" />
                  </label>
                  <label>
                    Tracking number
                    <input #trackingNumber maxlength="120" autocomplete="off" />
                  </label>
                  <button
                    type="button"
                    [disabled]="!carrier.value.trim() || !trackingNumber.value.trim()"
                    (click)="update(order.id, 'SHIPPED', carrier.value, trackingNumber.value)"
                  >
                    Mark shipped
                  </button>
                } @else {
                  <p>A successful payment is required before shipping.</p>
                }
                <button type="button" (click)="update(order.id, 'CANCELLED')">Cancel</button>
              } @else if (order.status === 'SHIPPED') {
                <button type="button" (click)="update(order.id, 'DELIVERED')">Deliver</button>
              } @else if (order.status === 'PENDING') {
                <button type="button" (click)="update(order.id, 'CONFIRMED')">Confirm</button>
              } @else {
                No actions
              }
            </td>
            <td>
              @for (returnRequest of returnRequestsFor(order); track returnRequest.id) {
                <strong>{{ returnRequest.status }}</strong><br />
                {{ returnRequest.reason }}<br />
                Refund amount: {{ returnRequest.refundAmount | money:order.currency }}<br />
                <ul>
                  @for (item of returnRequest.items; track item.orderItemId) {
                    <li>{{ item.productName }} ({{ item.sku }}) × {{ item.quantity }}</li>
                  }
                </ul>
                @if (returnRequest.returnCarrier && returnRequest.returnTrackingNumber) {
                  Return shipment: {{ returnRequest.returnCarrier }} · {{ returnRequest.returnTrackingNumber }}
                  @if (returnRequest.returnTrackingUrl) {
                    · <a [href]="returnRequest.returnTrackingUrl" target="_blank" rel="noopener noreferrer">
                      Track return
                    </a>
                  }
                  <br />
                }
                @if (returnRequest.status === 'REQUESTED') {
                  <label>
                    Admin note
                    <textarea #returnNote maxlength="1000"></textarea>
                  </label>
                  <button type="button"
                    (click)="reviewReturn(order.id, returnRequest.id, 'APPROVE', returnNote.value)">
                    Approve
                  </button>
                  <button type="button"
                    (click)="reviewReturn(order.id, returnRequest.id, 'REJECT', returnNote.value)">
                    Reject
                  </button>
                } @else if (returnRequest.status === 'APPROVED' || returnRequest.status === 'IN_TRANSIT') {
                  <label>
                    Return carrier
                    <input #returnCarrier name="returnCarrier" maxlength="80"
                      [value]="returnRequest.returnCarrier ?? ''" />
                  </label>
                  <label>
                    Return tracking number
                    <input #returnTrackingNumber name="returnTrackingNumber" maxlength="120"
                      [value]="returnRequest.returnTrackingNumber ?? ''" />
                  </label>
                  <button type="button"
                    [disabled]="!returnCarrier.value.trim() || !returnTrackingNumber.value.trim()"
                    (click)="updateReturnTracking(order.id, returnRequest.id,
                      returnCarrier.value, returnTrackingNumber.value)">
                    Save return tracking
                  </button>
                  <button type="button" (click)="confirmReturnReceived(order.id, returnRequest.id)">
                    Confirm receipt
                  </button>
                } @else if (returnRequest.status === 'RECEIVED') {
                  @if (returnRequest.receivedAt) {
                    Received {{ returnRequest.receivedAt | date:'short' }}<br />
                  }
                  <button type="button" (click)="receiveAndInspect(order.id, returnRequest.id)">
                    Inspect &amp; refund
                  </button>
                } @else if (returnRequest.adminNote) {
                  <br />Note: {{ returnRequest.adminNote }}
                }
                <hr />
              } @empty {
                No return request
              }
            </td>
          </tr>
        } @empty {
          <tr><td colspan="9">No orders match these filters.</td></tr>
        }
      </tbody>
    </table>
    }
    }
  `,
})
export class AdminOrdersComponent implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);
  readonly auth = inject(AuthService);
  readonly search = inject(OrderSearchStore);
  readonly error = signal<string | null>(null);
  readonly reconciling = signal(false);
  readonly activityOrderId = signal<number | null>(null);
  readonly shipmentTimelineOrderId = signal<number | null>(null);
  readonly exporting = signal(false);
  readonly exportError = signal<string | null>(null);

  exportOrders(): void {
    if (!this.auth.isAdmin() || this.exporting() || this.search.loading() || this.search.loadFailed()
      || this.search.error() || !this.search.result()) return;
    this.exportError.set(null);
    this.exporting.set(true);
    this.orderService.exportOrders(this.search.appliedFilters()).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.exporting.set(false)),
    ).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = 'orders.csv';
        document.body.appendChild(link);
        try {
          link.click();
        } finally {
          link.remove();
          setTimeout(() => URL.revokeObjectURL(url), 1000);
        }
      },
      error: () => this.exportError.set('Could not export orders. Please retry.'),
    });
  }

  toggleActivity(id: number): void {
    this.activityOrderId.set(this.activityOrderId() === id ? null : id);
  }

  toggleShipmentTimeline(id: number): void {
    this.shipmentTimelineOrderId.set(this.shipmentTimelineOrderId() === id ? null : id);
  }

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.error.set(null);
    this.search.load();
  }

  reconcile(id: number, currency: string, evidence: string): void {
    this.error.set(null);
    this.reconciling.set(true);
    this.orderService.reconcileCurrency(id, currency.trim().toUpperCase(), evidence.trim()).subscribe({
      next: () => { this.reconciling.set(false); this.reload(); },
      error: (err) => {
        this.reconciling.set(false);
        this.error.set(err.error?.message ?? 'Unable to reconcile currency.');
      },
    });
  }

  update(
    id: number,
    status: OrderStatus,
    carrier?: string,
    trackingNumber?: string,
  ): void {
    this.error.set(null);
    this.orderService.updateOrderStatus(id, status, carrier, trackingNumber).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to update order'),
    });
  }

  returnRequestsFor(order: OrderResponse): ReturnRequestResponse[] {
    return order.returnRequests ?? (order.returnRequest ? [order.returnRequest] : []);
  }

  reviewReturn(id: number, returnId: number, decision: 'APPROVE' | 'REJECT', adminNote: string): void {
    this.error.set(null);
    this.orderService.reviewReturn(id, returnId, decision, adminNote).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to review return'),
    });
  }

  receiveAndInspect(id: number, returnId: number): void {
    this.error.set(null);
    this.orderService.receiveAndInspectReturn(id, returnId).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to inspect returned order'),
    });
  }

  confirmReturnReceived(id: number, returnId: number): void {
    this.error.set(null);
    this.orderService.confirmReturnReceived(id, returnId).subscribe({
      next: () => this.reload(),
      error: (err) => this.error.set(err.error?.message ?? 'Unable to confirm return receipt.'),
    });
  }

  updateReturnTracking(id: number, returnId: number, carrier: string, trackingNumber: string): void {
    this.error.set(null);
    this.orderService.updateReturnTracking(id, returnId, carrier.trim(), trackingNumber.trim()).subscribe({
      next: () => this.reload(),
      error: err => this.error.set(err.error?.message ?? 'Unable to update return tracking.'),
    });
  }
}
