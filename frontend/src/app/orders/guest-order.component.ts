import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import {
  OrderResponse, ReturnRequestResponse, availableReturnQuantity, canRequestReturn, returnRequestsFor,
} from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { AccountService } from '../services/account.service';
import { AuthService } from '../auth/auth.service';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-guest-order',
  standalone: true,
  imports: [DatePipe, MoneyPipe, RouterLink, ShipmentTrackingTimelineComponent],
  template: `
    <h2>Order tracking</h2>
    @if (loading()) {
      <p>Loading your order...</p>
    }
    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }
    @if (order(); as currentOrder) {
      <section>
        <h3>Order {{ currentOrder.orderNumber }}</h3>
        <p>Order status: {{ currentOrder.status }}</p>
        <p>Payment status: {{ payment()?.status ?? currentOrder.paymentStatus ?? 'NOT_PAID' }}</p>
        @if (currentOrder.carrier && currentOrder.trackingNumber) {
          <p>
            Carrier: {{ currentOrder.carrier }} · Tracking: {{ currentOrder.trackingNumber }}
            @if (currentOrder.trackingUrl) {
              · <a [href]="currentOrder.trackingUrl" target="_blank" rel="noopener noreferrer">Track with carrier</a>
            }
            @if (currentOrder.estimatedDeliveryAt) {
              <br />Estimated delivery {{ currentOrder.estimatedDeliveryAt | date:'medium' }}
            }
          </p>
          <app-shipment-tracking-timeline [orderId]="currentOrder.id" [guestToken]="token" />
        }
        <p>
          <a [routerLink]="['/track-order']" [queryParams]="{ token: token }">
            Open the order tracking dashboard
          </a>
        </p>
        <p><strong>Total: {{ currentOrder.totalAmount | money:currentOrder.currency }}</strong></p>
        <ul>
          @for (item of currentOrder.items; track item.id) {
            <li>{{ item.productNameSnapshot }} × {{ item.quantity }}</li>
          }
        </ul>
        <section aria-label="Returns">
          <h3>Returns</h3>
          @for (request of returnRequestsFor(currentOrder); track request.id) {
            <p>
              Status: {{ request.status }} · Reason: {{ request.reason }}<br />
              @if (request.status !== 'REJECTED' && !request.exchange) {
                Refund amount: {{ request.refundAmount | money:currentOrder.currency }}<br />
              }
              @if (request.exchange; as exchange) {
                Replacement: {{ exchange.productName }} ({{ exchange.sku }}) × {{ exchange.quantity }}<br />
                @if (exchange.carrier && exchange.trackingNumber) {
                  Replacement shipment: {{ exchange.carrier }} · {{ exchange.trackingNumber }}
                  @if (exchange.trackingUrl) {
                    · <a [href]="exchange.trackingUrl" target="_blank" rel="noopener noreferrer">Track replacement</a>
                  }
                  <br />
                }
              }
              @if (request.adminNote) { Note: {{ request.adminNote }}<br /> }
              @if (request.returnCarrier && request.returnTrackingNumber) {
                Return shipment: {{ request.returnCarrier }} · {{ request.returnTrackingNumber }}
                @if (request.returnTrackingUrl) {
                  · <a [href]="request.returnTrackingUrl" target="_blank" rel="noopener noreferrer">Track return</a>
                }
              }
            </p>
            <ul>
              @for (item of request.items; track item.orderItemId) {
                <li>{{ item.productName }} ({{ item.sku }}) × {{ item.quantity }}</li>
              }
            </ul>
            @if (request.status === 'APPROVED' || request.status === 'IN_TRANSIT') {
              <label>Return carrier
                <input #carrier maxlength="80" [value]="request.returnCarrier ?? ''"
                  (input)="clearReturnFeedback()" />
              </label>
              <label>Return tracking number
                <input #tracking maxlength="120" [value]="request.returnTrackingNumber ?? ''"
                  (input)="clearReturnFeedback()" />
              </label>
              <button type="button" [disabled]="returnBusy() || !carrier.value.trim() || !tracking.value.trim()"
                (click)="submitReturnTracking(request.id, carrier.value, tracking.value)">
                {{ request.status === 'IN_TRANSIT' ? 'Update return tracking' : 'Submit return tracking' }}
              </button>
            }
          }
          @if (canRequestReturn(currentOrder)) {
            <p>Return eligibility is based on the configured window after delivery.</p>
            @for (item of currentOrder.items; track item.id) {
              @if (availableReturnQuantity(currentOrder, item.id) > 0) {
                <label>
                  {{ item.productNameSnapshot }} ({{ item.skuSnapshot }}) return quantity
                  <input type="number" min="0" [max]="availableReturnQuantity(currentOrder, item.id)"
                    [value]="returnQuantities()[item.id] ?? 0"
                    [attr.aria-label]="'Return quantity for ' + item.skuSnapshot"
                    (input)="setReturnQuantity(item.id, availableReturnQuantity(currentOrder, item.id), $event)" />
                </label><br />
              }
            }
            <label>Return reason
              <textarea #reason maxlength="1000" [value]="returnReason()"
                (input)="returnReason.set(reason.value); clearReturnFeedback()"></textarea>
            </label>
            <button type="button" [disabled]="returnBusy() || !returnReason().trim() || !hasSelectedItems()"
              (click)="requestReturn(returnReason())">
              {{ returnBusy() ? 'Submitting...' : 'Request selected items' }}
            </button>
          }
          @if (returnMessage()) { <p role="status">{{ returnMessage() }}</p> }
          @if (returnError()) { <p role="alert">{{ returnError() }}</p> }
        </section>
        @if (paymentRequired(currentOrder)) {
          <button type="button" [disabled]="paying()" (click)="pay()">
            {{ paying() ? 'Redirecting...' : 'Pay now' }}
          </button>
        }
        @if (payment()) {
          <button type="button" [disabled]="paying()" (click)="refreshPayment()">Refresh payment status</button>
        }
        @if (auth.isAuthenticated()) {
          <button type="button" [disabled]="claiming()" (click)="claimOrder()">
            {{ claiming() ? 'Sending confirmation...' : 'Add this order to my account' }}
          </button>
        } @else {
          <p>
            <a routerLink="/register">Create an account</a> or
            <a routerLink="/login">sign in</a>, then reopen this link to add the order to your history.
          </p>
        }
        @if (claimMessage()) {
          <p role="status">{{ claimMessage() }}</p>
        }
      </section>
    }
    <p><a routerLink="/">Continue shopping</a></p>
  `,
})
export class GuestOrderComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly cart = inject(CartService);
  private readonly payments = inject(PaymentService);
  private readonly accountService = inject(AccountService);
  private readonly orderService = inject(OrderService);
  readonly auth = inject(AuthService);
  readonly order = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly loading = signal(true);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly claimMessage = signal<string | null>(null);
  readonly claiming = signal(false);
  readonly returnQuantities = signal<Record<number, number>>({});
  readonly returnReason = signal('');
  readonly returnBusy = signal(false);
  readonly returnMessage = signal<string | null>(null);
  readonly returnError = signal<string | null>(null);
  readonly returnRequestsFor = returnRequestsFor;
  readonly availableReturnQuantity = availableReturnQuantity;
  readonly canRequestReturn = canRequestReturn;
  token = '';
  private paymentKey = crypto.randomUUID();

  ngOnInit(): void {
    this.route.queryParamMap.subscribe((params) => {
      this.token = params.get('token') ?? '';
      this.order.set(null);
      this.returnQuantities.set({});
      this.returnReason.set('');
      this.returnBusy.set(false);
      this.returnError.set(null);
      this.returnMessage.set(null);
      this.errorMessage.set(null);
      this.payment.set(null);
      this.loading.set(true);
      if (!this.token) {
        this.errorMessage.set('This order link is invalid.');
        this.loading.set(false);
        return;
      }
      const token = this.token;
      this.cart.getGuestOrder(token).subscribe({
        next: (result) => {
          if (this.token !== token) return;
          this.order.set(result.order);
          this.loading.set(false);
          if (params.get('payment') && Number(params.get('order_id')) === result.order.id) {
            this.refreshPayment();
          }
        },
        error: () => {
          if (this.token !== token) return;
          this.errorMessage.set('This order link is invalid or expired.');
          this.loading.set(false);
        },
      });
    });
  }

  paymentRequired(order: OrderResponse): boolean {
    const status = this.payment()?.status ?? order.paymentStatus;
    return order.status !== 'CANCELLED' && (!status || status === 'PENDING' || status === 'FAILED');
  }

  pay(): void {
    const order = this.order();
    if (!order) return;
    sessionStorage.setItem(`guest-order-${order.id}`, this.token);
    this.paying.set(true);
    this.payments.payOrder(order.id, { paymentMethod: 'STRIPE' }, this.paymentKey, this.token).subscribe({
      next: (payment) => {
        this.payment.set(payment);
        this.paying.set(false);
        if (payment.checkoutUrl) window.location.assign(payment.checkoutUrl);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not start payment.');
        this.paying.set(false);
      },
    });
  }

  refreshPayment(): void {
    const order = this.order();
    if (!order) return;
    this.paying.set(true);
    this.payments.getPayment(order.id, this.token).subscribe({
      next: (payment) => {
        this.payment.set(payment);
        this.paying.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not load payment status.');
        this.paying.set(false);
      },
    });
  }

  claimOrder(): void {
    if (!this.token) return;
    this.claiming.set(true);
    this.claimMessage.set(null);
    this.accountService.requestGuestOrderClaim(this.token).subscribe({
      next: () => {
        this.claimMessage.set('Confirmation sent. Open the link in your email to add this order to your account.');
        this.claiming.set(false);
      },
      error: (error) => {
        this.errorMessage.set(error.error?.message ?? 'Could not start the order claim.');
        this.claiming.set(false);
      },
    });
  }

  setReturnQuantity(itemId: number, max: number, event: Event): void {
    if (!(event.currentTarget instanceof HTMLInputElement)) return;
    const parsed = Number(event.currentTarget.value);
    const quantity = Number.isSafeInteger(parsed) && parsed > 0 ? Math.min(parsed, max) : 0;
    event.currentTarget.value = String(quantity);
    this.returnQuantities.update(current => ({ ...current, [itemId]: quantity }));
  }

  hasSelectedItems(): boolean {
    return Object.values(this.returnQuantities()).some(quantity => quantity > 0);
  }

  clearReturnFeedback(): void {
    this.returnError.set(null);
    this.returnMessage.set(null);
  }

  requestReturn(reason: string): void {
    const items = Object.entries(this.returnQuantities())
      .filter(([, quantity]) => quantity > 0)
      .map(([orderItemId, quantity]) => ({ orderItemId: Number(orderItemId), quantity }));
    if (!reason.trim() || !items.length || this.returnBusy()) return;
    this.returnBusy.set(true);
    this.returnError.set(null);
    this.returnMessage.set(null);
    const token = this.token;
    this.orderService.requestGuestReturn(token, reason.trim(), items).subscribe({
      next: result => {
        if (this.token !== token) return;
        this.updateReturn(result);
        this.returnQuantities.set({});
        this.returnReason.set('');
        this.returnMessage.set('Return request submitted.');
        this.returnBusy.set(false);
      },
      error: error => {
        if (this.token !== token) return;
        this.returnError.set(error.error?.message ?? 'Could not submit this return request.');
        this.returnBusy.set(false);
      },
    });
  }

  submitReturnTracking(returnId: number, carrier: string, tracking: string): void {
    if (!carrier.trim() || !tracking.trim() || this.returnBusy()) return;
    this.returnBusy.set(true);
    this.returnError.set(null);
    this.returnMessage.set(null);
    const token = this.token;
    this.orderService.submitGuestReturnTracking(token, returnId, carrier.trim(), tracking.trim()).subscribe({
      next: result => {
        if (this.token !== token) return;
        this.updateReturn(result);
        this.returnMessage.set('Return tracking submitted.');
        this.returnBusy.set(false);
      },
      error: error => {
        if (this.token !== token) return;
        this.returnError.set(error.error?.message ?? 'Could not submit return tracking.');
        this.returnBusy.set(false);
      },
    });
  }

  private updateReturn(result: ReturnRequestResponse): void {
    this.order.update(order => {
      if (!order || order.id !== result.orderId) return order;
      const returns = returnRequestsFor(order).filter(request => request.id !== result.id);
      return { ...order, returnRequests: [result, ...returns], returnRequest: result };
    });
  }
}
