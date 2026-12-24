import { DatePipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { OrderResponse } from '../models/order.model';
import { ShipmentNotificationPreferences } from '../models/account.model';
import { AccountService } from '../services/account.service';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';
import { ShipmentTrackingTimelineComponent } from './shipment-tracking-timeline.component';

@Component({
  selector: 'app-order-tracking',
  standalone: true,
  imports: [DatePipe, FormsModule, RouterLink, ShipmentTrackingTimelineComponent],
  template: `
    <h2>Track an order</h2>
    <p>Sign in to find your order, or use the access token from your guest order link.</p>

    @if (auth.isAuthenticated()) {
      <form (ngSubmit)="searchOrder()">
        <label>
          Order number
          <input name="orderNumber" [(ngModel)]="orderNumber" required maxlength="40" autocomplete="off" />
        </label>
        <button type="submit" [disabled]="loading()">Find order</button>
      </form>
    } @else {
      <p><a routerLink="/login">Sign in</a> to find orders on your account.</p>
    }

    <form (ngSubmit)="loadGuestOrder()">
      <label>
        Guest order access token
        <input name="guestToken" type="password" [(ngModel)]="guestTokenInput"
          required autocomplete="off" />
      </label>
      <button type="submit" [disabled]="loading()">Track guest order</button>
    </form>

    @if (loading()) { <p>Loading order tracking...</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (searchResults().length) {
      <section aria-label="Matching orders">
        <h3>Matching orders</h3>
        <ul>
          @for (match of searchResults(); track match.id) {
            <li>
              <button type="button" (click)="selectOrder(match)">
                {{ match.orderNumber }} — {{ match.status }} — {{ match.createdAt | date:'mediumDate' }}
              </button>
            </li>
          }
        </ul>
      </section>
    }

    @if (order(); as currentOrder) {
      <section aria-label="Order tracking details">
        <h3>Order {{ currentOrder.orderNumber }}</h3>
        <p>Current status: <strong>{{ currentOrder.status.replaceAll('_', ' ') }}</strong></p>
        @if (currentOrder.shippedAt) { <p>Shipped {{ currentOrder.shippedAt | date:'medium' }}</p> }
        @if (currentOrder.deliveredAt) { <p>Delivered {{ currentOrder.deliveredAt | date:'medium' }}</p> }
        @if (currentOrder.estimatedDeliveryAt) {
          <p>Estimated delivery: {{ currentOrder.estimatedDeliveryAt | date:'medium' }}</p>
        }
        @if (deliveryExceptionReported()) {
          <p role="alert">
            A carrier update reported a delivery exception. Check the shipment updates or carrier tracking
            for the latest information.
          </p>
        }
        @if (currentOrder.carrier && currentOrder.trackingNumber) {
          <p>
            Carrier: {{ currentOrder.carrier }} · Tracking: {{ currentOrder.trackingNumber }}
            @if (currentOrder.trackingUrl) {
              · <a [href]="currentOrder.trackingUrl" target="_blank" rel="noopener noreferrer">
                Open carrier tracking
              </a>
              <button type="button" (click)="copyTrackingLink(currentOrder.trackingUrl!)">
                Copy tracking link
              </button>
            }
          </p>
        } @else {
          <p>A carrier tracking number is not available yet.</p>
        }
        @if (copyMessage()) { <p role="status">{{ copyMessage() }}</p> }
        @if (guestAccessToken) {
          <app-shipment-tracking-timeline
            [orderId]="currentOrder.id" [guestToken]="guestAccessToken"
            (deliveryExceptionReported)="deliveryExceptionReported.set(true)" />
        } @else {
          <app-shipment-tracking-timeline [orderId]="currentOrder.id"
            (deliveryExceptionReported)="deliveryExceptionReported.set(true)" />
        }
      </section>

      @if (returnRequestsFor(currentOrder).length) {
        <section aria-label="Return and exchange shipments">
          <h3>Returns and exchanges</h3>
          @for (request of returnRequestsFor(currentOrder); track request.id) {
            <article>
              <h4>Return #{{ request.id }} — {{ request.status.replaceAll('_', ' ') }}</h4>
              @if (request.returnCarrier && request.returnTrackingNumber) {
                <p>
                  Return shipment: {{ request.returnCarrier }} · {{ request.returnTrackingNumber }}
                  @if (request.returnTrackingUrl) {
                    · <a [href]="request.returnTrackingUrl" target="_blank" rel="noopener noreferrer">
                      Open return tracking
                    </a>
                    <button type="button" (click)="copyTrackingLink(request.returnTrackingUrl!)">
                      Copy return tracking link
                    </button>
                  }
                </p>
              }
              @if (request.exchange; as exchange) {
                <p>Replacement: {{ exchange.productName }} · {{ exchange.sku }}</p>
                @if (exchange.carrier && exchange.trackingNumber) {
                  <p>
                    Replacement shipment: {{ exchange.carrier }} · {{ exchange.trackingNumber }}
                    @if (exchange.trackingUrl) {
                      · <a [href]="exchange.trackingUrl" target="_blank" rel="noopener noreferrer">
                        Open replacement tracking
                      </a>
                      <button type="button" (click)="copyTrackingLink(exchange.trackingUrl!)">
                        Copy replacement tracking link
                      </button>
                    }
                  </p>
                }
              }
            </article>
          }
        </section>
      }

      <section aria-label="Shipment email preferences">
        <h3>Email updates</h3>
        @if (auth.isAuthenticated()) {
          @if (preferenceLoading()) {
            <p>Loading your email preferences...</p>
          } @else if (preferenceError()) {
            <p role="alert">{{ preferenceError() }}</p>
          } @else if (preferences(); as currentPreferences) {
            <ul>
              <li>Out for delivery: {{ enabledLabel(currentPreferences.outForDeliveryEmails) }}</li>
              <li>Delivery exceptions: {{ enabledLabel(currentPreferences.deliveryExceptionEmails) }}</li>
              <li>Exception resolutions: {{ enabledLabel(currentPreferences.deliveryExceptionResolutionEmails) }}</li>
              <li>Estimated delivery changes: {{ enabledLabel(currentPreferences.estimatedDeliveryEmails) }}</li>
            </ul>
            <a routerLink="/account">Manage shipment email preferences</a>
          }
        } @else {
          <p>Guest order email updates are sent to the address used at checkout.</p>
        }
      </section>
    }
    <p><a routerLink="/">Continue shopping</a></p>
  `,
})
export class OrderTrackingComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly orders = inject(OrderService);
  private readonly cart = inject(CartService);
  private readonly accounts = inject(AccountService);
  readonly auth = inject(AuthService);

  orderNumber = '';
  guestTokenInput = '';
  guestAccessToken = '';
  readonly order = signal<OrderResponse | null>(null);
  readonly searchResults = signal<OrderResponse[]>([]);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly copyMessage = signal<string | null>(null);
  readonly deliveryExceptionReported = signal(false);
  readonly preferences = signal<ShipmentNotificationPreferences | null>(null);
  readonly preferenceLoading = signal(false);
  readonly preferenceError = signal<string | null>(null);
  private readonly subscriptions = new Subscription();

  ngOnInit(): void {
    this.subscriptions.add(this.route.queryParamMap.subscribe(params => {
      const token = params.get('token');
      if (token) {
        this.guestTokenInput = '';
        this.loadGuestOrder(token);
        void this.router.navigate([], {
          relativeTo: this.route,
          queryParams: { token: null },
          queryParamsHandling: 'merge',
          replaceUrl: true,
        });
        return;
      }
      const orderNumber = params.get('orderNumber');
      if (orderNumber && this.auth.isAuthenticated()) {
        this.orderNumber = orderNumber;
        this.searchOrder();
      }
    }));
  }

  ngOnDestroy(): void {
    this.subscriptions.unsubscribe();
  }

  searchOrder(): void {
    const query = this.orderNumber.trim();
    if (!query || !this.auth.isAuthenticated()) return;
    this.loading.set(true);
    this.error.set(null);
    this.order.set(null);
    this.deliveryExceptionReported.set(false);
    this.searchResults.set([]);
    this.guestAccessToken = '';
    this.preferences.set(null);
    this.subscriptions.add(this.orders.searchOrders({
      q: query, status: '', paymentStatus: '', from: '', to: '',
    }, 0).subscribe({
      next: result => {
        const exactMatches = result.orders.filter(
          candidate => candidate.orderNumber.toLowerCase() === query.toLowerCase(),
        );
        this.searchResults.set(exactMatches);
        if (exactMatches.length === 1) this.selectOrder(exactMatches[0]);
        else if (!exactMatches.length) this.error.set('No order matched that order number.');
        this.loading.set(false);
      },
      error: () => {
        this.error.set('Could not search your orders. Please try again.');
        this.loading.set(false);
      },
    }));
  }

  loadGuestOrder(token = this.guestTokenInput.trim()): void {
    if (!token) return;
    this.loading.set(true);
    this.error.set(null);
    this.order.set(null);
    this.deliveryExceptionReported.set(false);
    this.searchResults.set([]);
    this.preferences.set(null);
    this.guestAccessToken = token;
    this.guestTokenInput = '';
    this.subscriptions.add(this.cart.getGuestOrder(token).subscribe({
      next: result => {
        this.order.set(result.order);
        this.loading.set(false);
      },
      error: () => {
        this.guestAccessToken = '';
        this.error.set('This guest order token is invalid or expired.');
        this.loading.set(false);
      },
    }));
  }

  selectOrder(order: OrderResponse): void {
    this.order.set(order);
    this.searchResults.set([]);
    this.guestAccessToken = '';
    this.loadPreferences();
  }

  returnRequestsFor(order: OrderResponse) {
    return order.returnRequests ?? (order.returnRequest ? [order.returnRequest] : []);
  }

  enabledLabel(enabled: boolean): string {
    return enabled ? 'On' : 'Off';
  }

  async copyTrackingLink(url: string): Promise<void> {
    this.copyMessage.set(null);
    try {
      await navigator.clipboard.writeText(url);
      this.copyMessage.set('Tracking link copied.');
    } catch {
      this.copyMessage.set('Could not copy the tracking link. You can open it with the carrier instead.');
    }
  }

  private loadPreferences(): void {
    if (!this.auth.isAuthenticated()) return;
    this.preferenceLoading.set(true);
    this.preferenceError.set(null);
    this.subscriptions.add(this.accounts.getShipmentNotificationPreferences().subscribe({
      next: preferences => {
        this.preferences.set(preferences);
        this.preferenceLoading.set(false);
      },
      error: () => {
        this.preferenceError.set('Could not load shipment email preferences.');
        this.preferenceLoading.set(false);
      },
    }));
  }
}
