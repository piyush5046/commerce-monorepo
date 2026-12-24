import { DatePipe } from '@angular/common';
import { Component, EventEmitter, inject, Input, OnDestroy, OnInit, Output, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { ShipmentTrackingTimeline } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-shipment-tracking-timeline',
  standalone: true,
  imports: [DatePipe],
  template: `
    <section aria-label="Shipment updates">
      <h3>Shipment updates</h3>
      @if (loading()) {
        <p>Loading shipment updates...</p>
      } @else if (error()) {
        <p role="alert">{{ error() }}</p>
        <button type="button" (click)="load(page())">Retry shipment updates</button>
      } @else if (timeline(); as result) {
        <ol>
          @for (event of result.events; track event.id) {
            <li>
              <time>{{ event.occurredAt | date:'medium' }}</time> —
              {{ label(event.status) }}
              @if (event.location) { <span> · {{ event.location }}</span> }
            </li>
          } @empty {
            <li>No carrier updates have been received yet.</li>
          }
        </ol>
        <button type="button" [disabled]="result.page === 0" (click)="load(result.page - 1)">Previous</button>
        <span> Page {{ result.page + 1 }} </span>
        <button type="button" [disabled]="!result.hasNext" (click)="load(result.page + 1)">Next</button>
        <button type="button" (click)="load(result.page)">Refresh shipment updates</button>
      }
    </section>
  `,
})
export class ShipmentTrackingTimelineComponent implements OnInit, OnDestroy {
  @Input({ required: true }) orderId!: number;
  @Input() guestToken: string | null = null;
  @Output() deliveryExceptionReported = new EventEmitter<void>();

  private readonly orders = inject(OrderService);
  private readonly cart = inject(CartService);
  private request?: Subscription;
  readonly timeline = signal<ShipmentTrackingTimeline | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly page = signal(0);

  ngOnInit(): void { this.load(0); }
  ngOnDestroy(): void { this.request?.unsubscribe(); }

  label(status: string): string {
    return status.replaceAll('_', ' ').toLowerCase();
  }

  load(page: number): void {
    this.request?.unsubscribe();
    this.page.set(page);
    this.loading.set(true);
    this.error.set(null);
    const source = this.guestToken
      ? this.cart.getGuestShipmentEvents(this.guestToken, page)
      : this.orders.getShipmentEvents(this.orderId, page);
    this.request = source.subscribe({
      next: result => {
        this.timeline.set(result);
        if (result.events.some(event => event.status === 'DELIVERY_EXCEPTION')) {
          this.deliveryExceptionReported.emit();
        }
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Could not load shipment updates.');
      },
    });
  }
}
