import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';
import { AccountService } from '../services/account.service';
import { AuthService } from '../auth/auth.service';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';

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
        @if ((payment()?.status ?? currentOrder.paymentStatus) !== 'SUCCEEDED' && currentOrder.status !== 'CANCELLED') {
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
  readonly auth = inject(AuthService);
  readonly order = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly loading = signal(true);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly claimMessage = signal<string | null>(null);
  readonly claiming = signal(false);
  private token = '';
  private paymentKey = crypto.randomUUID();

  ngOnInit(): void {
    this.route.queryParamMap.subscribe((params) => {
      this.token = params.get('token') ?? '';
      if (!this.token) {
        this.errorMessage.set('This order link is invalid.');
        this.loading.set(false);
        return;
      }
      this.cart.getGuestOrder(this.token).subscribe({
        next: (result) => {
          this.order.set(result.order);
          this.loading.set(false);
          if (params.get('payment') && Number(params.get('order_id')) === result.order.id) {
            this.refreshPayment();
          }
        },
        error: () => {
          this.errorMessage.set('This order link is invalid or expired.');
          this.loading.set(false);
        },
      });
    });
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
}
