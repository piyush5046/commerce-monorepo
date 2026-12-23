import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { PaymentService } from '../services/payment.service';
import { OrderResponse } from '../models/order.model';
import { PaymentResponse } from '../models/payment.model';

@Component({
  selector: 'app-guest-order',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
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
      </section>
    }
    <p><a routerLink="/">Continue shopping</a></p>
  `,
})
export class GuestOrderComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly cart = inject(CartService);
  private readonly payments = inject(PaymentService);
  readonly order = signal<OrderResponse | null>(null);
  readonly payment = signal<PaymentResponse | null>(null);
  readonly loading = signal(true);
  readonly paying = signal(false);
  readonly errorMessage = signal<string | null>(null);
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
}
