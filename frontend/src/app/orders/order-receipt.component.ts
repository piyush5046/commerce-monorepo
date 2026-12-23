import { formatDate, formatNumber } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map, Subscription } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderResponse } from '../models/order.model';
import { OrderService } from '../services/order.service';

function clean(value: string): string {
  return value.replace(/[\u0000-\u001f\u007f-\u009f\u2028\u2029\u202a-\u202e\u2066-\u2069]/g, ' ');
}

function amount(value: number): string {
  return formatNumber(value, 'en-US', '1.2-2');
}

export function receiptText(order: OrderResponse, generatedAt: Date): string {
  const lines = [
    'ORDER RECEIPT',
    `Order: ${clean(order.orderNumber)}`,
    `Ordered: ${formatDate(order.createdAt, 'yyyy-MM-dd HH:mm:ss', 'en-US', 'UTC')} UTC`,
    `Generated: ${formatDate(generatedAt, 'yyyy-MM-dd HH:mm:ss', 'en-US', 'UTC')} UTC`,
    `Order status: ${order.status}`,
    `Payment status: ${order.paymentStatus ?? 'NOT PAID'}`,
    `Currency: ${order.currency ?? 'unknown'}`,
  ];
  const returnRequests = order.returnRequests ?? (order.returnRequest ? [order.returnRequest] : []);
  for (const returnRequest of returnRequests) {
    const label = returnRequests.length === 1 ? 'Return status' : `Return #${returnRequest.id} status`;
    lines.push(`${label}: ${returnRequest.status}`);
  }
  lines.push('', 'ITEMS');
  for (const item of order.items) {
    const options = [
      item.variantSizeSnapshot ? `Size: ${clean(item.variantSizeSnapshot)}` : '',
      item.variantColorSnapshot ? `Color: ${clean(item.variantColorSnapshot)}` : '',
    ].filter(Boolean);
    lines.push(`${clean(item.productNameSnapshot)} (${clean(item.skuSnapshot)})`);
    if (options.length) lines.push(`  ${options.join(' | ')}`);
    lines.push(`  ${item.quantity} x ${amount(item.unitPriceSnapshot)} = ${amount(item.lineTotal)}`);
  }
  lines.push(
    '',
    `Subtotal: ${amount(order.subtotalAmount)}`,
    `Discount${order.couponCode ? ` (${clean(order.couponCode)})` : ''}: -${amount(order.discountAmount)}`,
    `Shipping (${clean(order.shippingOptionCode)}): ${amount(order.shippingAmount)}`,
    `Tax: ${amount(order.taxAmount)}`,
    `Original order total: ${amount(order.totalAmount)}`,
    '',
    'SHIP TO',
  );
  const address = order.shippingAddress;
  if (address) {
    lines.push(clean(address.recipientName), clean(address.addressLine1));
    if (address.addressLine2) lines.push(clean(address.addressLine2));
    lines.push(`${clean(address.city)}, ${clean(address.region)} ${clean(address.postalCode)}`, clean(address.country));
  } else {
    lines.push('Not available');
  }
  lines.push(
    '',
    ...(order.currency === null ? ['Currency was not recorded for this order.'] : []),
    'The total is the original order total, not a balance after refunds.',
    'Statuses are current when this receipt was generated.',
    'This order summary is not proof of payment or a tax invoice.',
  );
  return lines.join('\n') + '\n';
}

@Component({
  selector: 'app-order-receipt',
  standalone: true,
  imports: [RouterLink],
  template: `
    <section class="order-receipt">
      <div class="receipt-actions">
        <p><a routerLink="/orders">Back to orders</a>
          @if (auth.isAdmin()) { · <a routerLink="/admin/orders">Admin orders</a> }
        </p>
        <h2>Order receipt</h2>
        @if (text()) {
          <button type="button" (click)="print()">Print / save as PDF</button>
          <button type="button" (click)="download()">Download text receipt</button>
          <button type="button" (click)="load()">Refresh status</button>
          <p>Downloaded receipts contain shipping details; store them securely.</p>
        }
      </div>
      @if (loading()) {
        <p>Loading receipt...</p>
      } @else if (error()) {
        <p role="alert">{{ error() }}</p>
        @if (orderId !== null) { <button type="button" class="receipt-actions" (click)="load()">Retry</button> }
      } @else if (text(); as receipt) {
        <pre>{{ receipt }}</pre>
      }
    </section>
  `,
  styles: [`
    pre { white-space: pre-wrap; overflow-wrap: anywhere; font: inherit; line-height: 1.5; }
    .receipt-actions button { margin-right: 0.5rem; }
    @media print { .receipt-actions { display: none; } }
  `],
})
export class OrderReceiptComponent implements OnInit, OnDestroy {
  private readonly orders = inject(OrderService);
  private readonly route = inject(ActivatedRoute);
  readonly auth = inject(AuthService);
  private routeSubscription?: Subscription;
  private request?: Subscription;
  orderId: number | null = null;
  readonly text = signal<string | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.routeSubscription = this.route.paramMap.subscribe(params => {
      const value = params.get('id');
      if (!value || !/^[1-9]\d*$/.test(value) || !Number.isSafeInteger(Number(value))) {
        this.request?.unsubscribe();
        this.orderId = null;
        this.text.set(null);
        this.loading.set(false);
        this.error.set('Invalid order ID.');
        return;
      }
      this.orderId = Number(value);
      this.load();
    });
  }

  ngOnDestroy(): void { this.routeSubscription?.unsubscribe(); this.request?.unsubscribe(); }

  load(): void {
    if (this.orderId === null) return;
    this.request?.unsubscribe();
    this.text.set(null);
    this.error.set(null);
    this.loading.set(true);
    this.request = this.orders.getOrder(this.orderId).pipe(
      map(order => receiptText(order, new Date())),
    ).subscribe({
      next: text => {
        this.text.set(text);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.error.set(error.status === 403 ? 'You do not have access to this order.'
          : error.status === 404 ? 'Order not found.'
          : error.status === 401 ? 'Your session has expired. Sign in again.'
          : 'Could not load the receipt.');
      },
    });
  }

  print(): void {
    if (this.text()) window.print();
  }

  download(): void {
    const text = this.text();
    if (text === null || this.orderId === null) return;
    const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `order-${this.orderId}-receipt.txt`;
    document.body.appendChild(link);
    try {
      link.click();
    } finally {
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    }
  }
}
