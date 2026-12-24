import { DatePipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, inject, OnInit, signal } from '@angular/core';
import { OrderService } from '../services/order.service';
import { ProductReviewService } from '../services/product-review.service';
import { OrderResponse, ReturnRequestResponse } from '../models/order.model';
import { Product } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { RouterLink } from '@angular/router';
import { OrderActivityComponent } from './order-activity.component';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';
import { OrderSearchControlsComponent } from './order-search-controls.component';
import { OrderSearchStore } from './order-search.store';
import { BuyAgainComponent } from './buy-again.component';

@Component({
  selector: 'app-orders-history',
  standalone: true,
  imports: [
    MoneyPipe, DatePipe, RouterLink, OrderActivityComponent, ShipmentTrackingTimelineComponent,
    OrderSearchControlsComponent, BuyAgainComponent,
  ],
  providers: [OrderSearchStore],
  template: `
    <h2>Orders History</h2>
    <app-order-search-controls />
    @if (message()) {
      <p>{{ message() }}</p>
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
          <th>Total</th>
          <th>Created</th>
          <th>Items</th>
          <th>Ship to</th>
          <th>Fulfillment</th>
          <th>Return</th>
          <th>Action</th>
        </tr>
      </thead>
      <tbody>
        @for (order of page.orders; track order.id) {
          <tr>
            <td>{{ order.orderNumber }}</td>
            <td>{{ order.status }}</td>
            <td>{{ order.paymentStatus ?? 'NOT PAID' }}</td>
            <td>
              Subtotal: {{ order.subtotalAmount | money:order.currency }}<br />
              @if (order.couponCode) {
                {{ order.couponCode }}: −{{ order.discountAmount | money:order.currency }}<br />
              }
              Shipping: {{ order.shippingAmount | money:order.currency }}<br />
              Tax: {{ order.taxAmount | money:order.currency }}<br />
              Total: {{ order.totalAmount | money:order.currency }}
            </td>
            <td>{{ order.createdAt | date:'short' }}</td>
            <td>
              <ul>
                @for (item of order.items; track item.id) {
                  <li>
                    {{ item.skuSnapshot }} × {{ item.quantity }} @ {{ item.unitPriceSnapshot | money:order.currency }}
                    @if (item.variantSizeSnapshot) { Size: {{ item.variantSizeSnapshot }} }
                    @if (item.variantColorSnapshot) { Color: {{ item.variantColorSnapshot }} }
                    @if (order.status === 'DELIVERED') {
                      @if (item.reviewSubmitted) {
                        <br /><small>Review submitted</small>
                      } @else {
                        <div>
                          <label>
                            Rating
                            <select #rating aria-label="Product rating">
                              <option value="5">5 stars</option>
                              <option value="4">4 stars</option>
                              <option value="3">3 stars</option>
                              <option value="2">2 stars</option>
                              <option value="1">1 star</option>
                            </select>
                          </label>
                          <textarea
                            #reviewText
                            maxlength="2000"
                            aria-label="Product review"
                            placeholder="Share your experience"
                          ></textarea>
                          <button
                            type="button"
                            [disabled]="!reviewText.value.trim() || reviewSubmittingId() !== null"
                            (click)="submitReview(item.productId, item.id, rating.value, reviewText.value)"
                          >
                            {{ reviewSubmittingId() === item.id ? 'Submitting...' : 'Submit review' }}
                          </button>
                        </div>
                      }
                    }
                  </li>
                }
              </ul>
            </td>
            <td>
              @if (order.shippingAddress; as address) {
                {{ address.recipientName }}<br />
                {{ address.addressLine1 }}@if (address.addressLine2) {, {{ address.addressLine2 }}}<br />
                {{ address.city }}, {{ address.region }} {{ address.postalCode }}, {{ address.country }}
              } @else {
                Not available
              }
            </td>
            <td>
              <a [routerLink]="['/track-order']" [queryParams]="{ orderNumber: order.orderNumber }">
                Tracking dashboard
              </a>
              <br />
              @if (order.carrier && order.trackingNumber) {
                {{ order.carrier }}<br />
                Tracking: {{ order.trackingNumber }}
                @if (order.trackingUrl) {
                  · <a [href]="order.trackingUrl" target="_blank" rel="noopener noreferrer">Track shipment</a>
                }
                @if (order.estimatedDeliveryAt) {
                  <br />Estimated delivery {{ order.estimatedDeliveryAt | date:'medium' }}
                }
                <br />
                @if (order.shippedAt) {
                  Shipped {{ order.shippedAt | date:'short' }}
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
              @for (returnRequest of returnRequestsFor(order); track returnRequest.id) {
                <strong>{{ returnRequest.status }}</strong><br />
                Reason: {{ returnRequest.reason }}
                @if (returnRequest.exchange; as exchange) {
                  <br />Exchange value: {{ exchange.unitPrice * exchange.quantity | money:order.currency }}
                  <br />Replacement: {{ exchange.productName }} ({{ exchange.sku }})
                  @if (exchange.variantSize) { · Size: {{ exchange.variantSize }} }
                  @if (exchange.variantColor) { · Color: {{ exchange.variantColor }} }
                  × {{ exchange.quantity }}
                  @if (exchange.carrier && exchange.trackingNumber) {
                    <br />Replacement shipment: {{ exchange.carrier }} · {{ exchange.trackingNumber }}
                    @if (exchange.trackingUrl) {
                      · <a [href]="exchange.trackingUrl" target="_blank" rel="noopener noreferrer">
                        Track replacement
                      </a>
                    }
                  }
                } @else if (returnRequest.status !== 'REJECTED') {
                  <br />Refund amount: {{ returnRequest.refundAmount | money:order.currency }}
                }
                <ul>
                  @for (item of returnRequest.items; track item.orderItemId) {
                    <li>{{ item.productName }} ({{ item.sku }}) × {{ item.quantity }}</li>
                  }
                </ul>
                @if (returnRequest.returnCarrier && returnRequest.returnTrackingNumber) {
                  <br />Return shipment: {{ returnRequest.returnCarrier }} · {{ returnRequest.returnTrackingNumber }}
                  @if (returnRequest.returnTrackingUrl) {
                    · <a [href]="returnRequest.returnTrackingUrl" target="_blank" rel="noopener noreferrer">
                      Track return
                    </a>
                  }
                }
                @if (returnRequest.status === 'APPROVED' || returnRequest.status === 'IN_TRANSIT') {
                  <br />
                  <label>
                    Return carrier
                    <input #returnCarrier maxlength="80" autocomplete="organization"
                      [value]="returnRequest.returnCarrier ?? ''" />
                  </label>
                  <label>
                    Return tracking number
                    <input #returnTrackingNumber maxlength="120" autocomplete="off"
                      [value]="returnRequest.returnTrackingNumber ?? ''" />
                  </label>
                  <button type="button"
                    [disabled]="!returnCarrier.value.trim() || !returnTrackingNumber.value.trim()
                      || trackingSubmittingId() === returnRequest.id"
                    (click)="submitReturnTracking(order.id, returnRequest.id,
                      returnCarrier.value, returnTrackingNumber.value)">
                    {{ trackingSubmittingId() === returnRequest.id ? 'Saving...' :
                      returnRequest.status === 'IN_TRANSIT' ? 'Update return tracking' : 'Submit return tracking' }}
                  </button>
                }
                <br />Requested {{ returnRequest.requestedAt | date:'short' }}
                @if (returnRequest.reviewedAt) {
                  <br />Reviewed {{ returnRequest.reviewedAt | date:'short' }}
                }
                @if (returnRequest.receivedAt) {
                  <br />Received {{ returnRequest.receivedAt | date:'short' }}
                }
                @if (returnRequest.adminNote) {
                  <br />Note: {{ returnRequest.adminNote }}
                }
                @if (returnRequest.completedAt) {
                  <br />Updated {{ returnRequest.completedAt | date:'short' }}
                }
                <hr />
              }
              @if (canRequestReturn(order)) {
                <p>Return eligibility is based on the configured window after delivery.</p>
                @for (item of order.items; track item.id) {
                  @if (availableReturnQuantity(order, item.id) > 0) {
                    <label>
                      {{ item.productNameSnapshot }} ({{ item.skuSnapshot }}) return quantity
                      <input type="number" min="0" [max]="availableReturnQuantity(order, item.id)"
                        [value]="returnQuantity(order.id, item.id)"
                        [attr.aria-label]="'Return quantity for ' + item.skuSnapshot"
                        (input)="setReturnQuantity(order.id, item.id,
                          availableReturnQuantity(order, item.id), $event)" />
                    </label><br />
                    <button type="button" [disabled]="exchangeLoadingId() !== null"
                      (click)="loadExchangeVariants(item.id, item.productFamilyId ?? item.productId)">
                      {{ exchangeLoadingId() === item.id ? 'Loading variants...' :
                        exchangeItemId() === item.id ? 'Reload exchange variants' : 'Exchange this item' }}
                    </button>
                    @if (exchangeItemId() === item.id) {
                      <div>
                        <label>
                          Replacement variant
                          <select #exchangeProduct>
                            <option value="">Select a same-price variant</option>
                            @for (variant of eligibleExchangeVariants(order.id, item); track variant.id) {
                              <option [value]="variant.id">
                                {{ variant.sku }}
                                @if (variant.variantSize) { · Size {{ variant.variantSize }} }
                                @if (variant.variantColor) { · Color {{ variant.variantColor }} }
                              </option>
                            }
                          </select>
                        </label>
                        @if (!eligibleExchangeVariants(order.id, item).length) {
                          <small>No different in-stock variant at the same price is available.</small>
                        }
                        <textarea #exchangeReason maxlength="1000" aria-label="Exchange reason"
                          placeholder="Reason for exchange"></textarea>
                        <button type="button"
                          [disabled]="!exchangeProduct.value || !exchangeReason.value.trim()
                            || returnQuantity(order.id, item.id) < 1 || exchangeSubmittingId() !== null"
                          (click)="requestExchange(order.id, item.id, exchangeProduct.value, exchangeReason.value)">
                          {{ exchangeSubmittingId() === item.id ? 'Submitting...' : 'Request exchange' }}
                        </button>
                      </div>
                    }
                  }
                }
                <textarea #returnReason maxlength="1000" aria-label="Return reason"></textarea>
                <button
                  type="button"
                  [disabled]="!returnReason.value.trim() || !hasSelectedReturnItems(order.id)"
                  (click)="requestReturn(order.id, returnReason.value)"
                >
                  Request selected items
                </button>
              } @else if (!returnRequestsFor(order).length) {
                No return requested
              } @else {
                No additional items remain eligible for return.
              }
            </td>
            <td>
              <app-buy-again [orderId]="order.id" />
              <a [routerLink]="['/orders', order.id, 'receipt']">Receipt</a>
              <button type="button" [attr.aria-expanded]="activityOrderId() === order.id"
                (click)="toggleActivity(order.id)">Activity</button>
              @if (activityOrderId() === order.id) {
                <app-order-activity [orderId]="order.id" />
              }
              @if (order.status === 'CONFIRMED') {
                <button type="button" (click)="cancel(order.id)">Cancel</button>
              }
            </td>
          </tr>
        } @empty {
          <tr><td colspan="10">No orders match these filters.</td></tr>
        }
      </tbody>
    </table>
    }
    }
  `,
})
export class OrdersHistoryComponent implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly productReviewService = inject(ProductReviewService);
  private readonly productService = inject(ProductService);
  readonly search = inject(OrderSearchStore);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly reviewSubmittingId = signal<number | null>(null);
  readonly trackingSubmittingId = signal<number | null>(null);
  readonly activityOrderId = signal<number | null>(null);
  readonly shipmentTimelineOrderId = signal<number | null>(null);
  readonly returnQuantities = signal<Record<number, Record<number, number>>>({});
  readonly exchangeVariantsByItem = signal<Record<number, Product[]>>({});
  readonly exchangeItemId = signal<number | null>(null);
  readonly exchangeLoadingId = signal<number | null>(null);
  readonly exchangeSubmittingId = signal<number | null>(null);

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
    this.search.load();
  }

  cancel(id: number): void {
    this.error.set(null);
    this.message.set(null);
    this.orderService.cancelOrder(id).subscribe({
      next: (order) => {
        if (order.paymentStatus === 'REFUND_PENDING') {
          this.message.set('Your refund is processing. The order will be cancelled when it is confirmed.');
        } else if (order.paymentStatus === 'REFUND_FAILED') {
          this.message.set('The refund could not be completed. Contact support for help.');
        }
        this.reload();
      },
      error: (error) => this.error.set(error.error?.message ?? 'Could not cancel this order.'),
    });
  }

  returnQuantity(orderId: number, orderItemId: number): number {
    return this.returnQuantities()[orderId]?.[orderItemId] ?? 0;
  }

  setReturnQuantity(orderId: number, orderItemId: number, maxQuantity: number, event: Event): void {
    if (!(event.currentTarget instanceof HTMLInputElement)) return;
    const parsed = Number(event.currentTarget.value);
    const quantity = Number.isSafeInteger(parsed) && parsed > 0 ? Math.min(parsed, maxQuantity) : 0;
    event.currentTarget.value = String(quantity);
    this.returnQuantities.update(selections => ({
      ...selections,
      [orderId]: { ...selections[orderId], [orderItemId]: quantity },
    }));
  }

  hasSelectedReturnItems(orderId: number): boolean {
    return Object.values(this.returnQuantities()[orderId] ?? {}).some(quantity => quantity > 0);
  }

  loadExchangeVariants(orderItemId: number, productFamilyId: number): void {
    this.error.set(null);
    this.exchangeItemId.set(orderItemId);
    this.exchangeLoadingId.set(orderItemId);
    this.productService.getVariants(productFamilyId).subscribe({
      next: variants => {
        this.exchangeVariantsByItem.update(current => ({ ...current, [orderItemId]: variants }));
        this.exchangeLoadingId.set(null);
      },
      error: error => {
        this.exchangeLoadingId.set(null);
        this.error.set(error.error?.message ?? 'Could not load exchange variants.');
      },
    });
  }

  eligibleExchangeVariants(orderId: number, item: OrderResponse['items'][number]): Product[] {
    const quantity = this.returnQuantity(orderId, item.id);
    return (this.exchangeVariantsByItem()[item.id] ?? []).filter(variant =>
      variant.id !== item.productId
      && Math.round(variant.price * 100) === Math.round(item.unitPriceSnapshot * 100)
      && quantity > 0
      && variant.stockQuantity >= quantity
    );
  }

  requestExchange(orderId: number, orderItemId: number, exchangeProductIdValue: string, reason: string): void {
    const quantity = this.returnQuantity(orderId, orderItemId);
    const exchangeProductId = Number(exchangeProductIdValue);
    if (!Number.isSafeInteger(exchangeProductId) || exchangeProductId <= 0 || quantity < 1 || !reason.trim()) return;
    this.error.set(null);
    this.message.set(null);
    this.exchangeSubmittingId.set(orderItemId);
    this.orderService.requestReturn(
      orderId,
      reason.trim(),
      [{ orderItemId, quantity }],
      exchangeProductId,
    ).subscribe({
      next: () => {
        this.exchangeSubmittingId.set(null);
        this.exchangeItemId.set(null);
        this.returnQuantities.update(selections => ({
          ...selections,
          [orderId]: { ...selections[orderId], [orderItemId]: 0 },
        }));
        this.message.set('Exchange request submitted.');
        this.reload();
      },
      error: error => {
        this.exchangeSubmittingId.set(null);
        this.error.set(error.error?.message ?? 'Could not submit this exchange request.');
      },
    });
  }

  returnRequestsFor(order: OrderResponse): ReturnRequestResponse[] {
    return order.returnRequests ?? (order.returnRequest ? [order.returnRequest] : []);
  }

  availableReturnQuantity(order: OrderResponse, orderItemId: number): number {
    const item = order.items.find(candidate => candidate.id === orderItemId);
    if (!item) return 0;
    const reserved = this.returnRequestsFor(order)
      .filter(request => request.status !== 'REJECTED')
      .flatMap(request => request.items)
      .filter(returnItem => returnItem.orderItemId === orderItemId)
      .reduce((total, returnItem) => total + returnItem.quantity, 0);
    return Math.max(0, item.quantity - reserved);
  }

  canRequestReturn(order: OrderResponse): boolean {
    return order.status === 'DELIVERED'
      && ['SUCCEEDED', 'REFUND_PENDING', 'PARTIALLY_REFUNDED', 'REFUNDED', 'REFUND_FAILED']
        .includes(order.paymentStatus ?? '')
      && order.items.some(item => this.availableReturnQuantity(order, item.id) > 0);
  }

  requestReturn(orderId: number, reason: string): void {
    this.error.set(null);
    this.message.set(null);
    const items = Object.entries(this.returnQuantities()[orderId] ?? {})
      .filter(([, quantity]) => quantity > 0)
      .map(([orderItemId, quantity]) => ({ orderItemId: Number(orderItemId), quantity }));
    if (!items.length || !reason.trim()) return;
    this.orderService.requestReturn(orderId, reason, items).subscribe({
      next: () => {
        this.returnQuantities.update(selections => {
          const next = { ...selections };
          delete next[orderId];
          return next;
        });
        this.message.set('Return request submitted.');
        this.reload();
      },
      error: (error) => this.error.set(error.error?.message ?? 'Could not submit this return request.'),
    });
  }

  submitReturnTracking(orderId: number, returnId: number, carrier: string, trackingNumber: string): void {
    this.error.set(null);
    this.message.set(null);
    this.trackingSubmittingId.set(returnId);
    this.orderService.submitReturnTracking(orderId, returnId, carrier.trim(), trackingNumber.trim()).subscribe({
      next: () => {
        this.trackingSubmittingId.set(null);
        this.message.set('Return tracking submitted.');
        this.reload();
      },
      error: (error) => {
        this.trackingSubmittingId.set(null);
        this.error.set(error.error?.message ?? 'Could not submit return tracking.');
      },
    });
  }

  submitReview(productId: number, orderItemId: number, rating: string, reviewText: string): void {
    this.error.set(null);
    this.message.set(null);
    this.reviewSubmittingId.set(orderItemId);
    this.productReviewService.submitReview(
      productId,
      orderItemId,
      Number(rating),
      reviewText,
    ).subscribe({
      next: () => {
        this.reviewSubmittingId.set(null);
        this.message.set('Review submitted and awaiting moderation.');
        this.reload();
      },
      error: (error) => {
        this.reviewSubmittingId.set(null);
        this.error.set(error.error?.message ?? 'Could not submit this review.');
      },
    });
  }
}