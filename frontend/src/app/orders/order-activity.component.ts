import { DatePipe } from '@angular/common';
import { Component, inject, Input, OnDestroy, OnInit, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { OrderTimeline } from '../models/order.model';
import { OrderService } from '../services/order.service';

@Component({
  selector: 'app-order-activity',
  standalone: true,
  imports: [DatePipe],
  template: `
    <section aria-label="Order activity">
      <h3>Order activity</h3>
      <p>Only activity recorded since this feature was enabled is shown; earlier history may be unavailable.</p>
      @if (loading()) {
        <p>Loading activity...</p>
      } @else if (error()) {
        <p role="alert">{{ error() }}</p>
        <button type="button" (click)="load(page())">Retry activity</button>
      } @else if (timeline(); as result) {
        <ol>
          @for (event of result.events; track event.id) {
            <li>
              <time>{{ event.createdAt | date:'medium' }}</time> —
              {{ event.category }}: {{ label(event.status) }}
              @if (showActor) { <span> — {{ event.actor ?? 'System' }}</span> }
            </li>
          } @empty {
            <li>No recorded activity for this order.</li>
          }
        </ol>
        <button type="button" [disabled]="result.page === 0" (click)="load(result.page - 1)">Previous</button>
        <span> Page {{ result.page + 1 }} </span>
        <button type="button" [disabled]="!result.hasNext" (click)="load(result.page + 1)">Next</button>
        <button type="button" (click)="load(result.page)">Refresh activity</button>
      }
    </section>
  `,
})
export class OrderActivityComponent implements OnInit, OnDestroy {
  @Input({ required: true }) orderId!: number;
  @Input() showActor = false;
  private readonly orders = inject(OrderService);
  private request?: Subscription;
  readonly timeline = signal<OrderTimeline | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly page = signal(0);

  ngOnInit(): void { this.load(0); }
  ngOnDestroy(): void { this.request?.unsubscribe(); }

  label(status: string): string { return status.replaceAll('_', ' ').toLowerCase(); }

  load(page: number): void {
    this.request?.unsubscribe();
    this.page.set(page);
    this.loading.set(true);
    this.error.set(null);
    this.request = this.orders.getActivity(this.orderId, page).subscribe({
      next: result => { this.timeline.set(result); this.loading.set(false); },
      error: () => { this.loading.set(false); this.error.set('Could not load order activity.'); },
    });
  }
}
