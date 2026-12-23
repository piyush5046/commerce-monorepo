import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import {
  AdminNotification, AdminNotificationService, NotificationFilters, NotificationPage,
} from '../services/admin-notification.service';

const STATUSES = ['', 'PENDING', 'PROCESSING', 'SENT', 'FAILED', 'CANCELLED'] as const;

@Component({
  selector: 'app-admin-notifications',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h2>Customer email notifications</h2>
    <p>Retries are queued for delivery; email sending must be enabled for them to run.</p>
    <form (submit)="$event.preventDefault(); apply(status.value, from.value, to.value)">
      <label>Status
        <select #status>
          <option value="">All statuses</option>
          <option value="PENDING">Pending</option>
          <option value="PROCESSING">Processing</option>
          <option value="SENT">Sent</option>
          <option value="FAILED">Failed</option>
          <option value="CANCELLED">Cancelled</option>
        </select>
      </label>
      <label>Created from (UTC) <input #from type="date" min="0001-01-01" max="9998-12-31" /></label>
      <label>Through (UTC) <input #to type="date" min="0001-01-01" max="9998-12-31" /></label>
      <button type="submit">Apply filters</button>
    </form>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (loading()) {
      <p>Loading notifications...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading notifications</button>
    } @else if (result(); as page) {
      <table border="1" cellpadding="8">
        <thead><tr><th>Created (UTC)</th><th>Recipient</th><th>Subject</th><th>Status</th>
          <th>Attempts</th><th>Last error</th><th>Next attempt / sent (UTC)</th><th>Action</th></tr></thead>
        <tbody>
          @for (item of page.items; track item.id) {
            <tr>
              <td>{{ item.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td>
              <td>{{ item.recipientEmail }}</td>
              <td>{{ item.subject }}</td>
              <td>{{ item.status }}</td>
              <td>{{ item.attempts }} ({{ item.retryGeneration }} manual retries)</td>
              <td>{{ item.lastError || '—' }}</td>
              <td>{{ (item.nextAttemptAt || item.sentAt) | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td>
              <td>
                @if (item.status === 'FAILED') {
                  @if (confirming()?.id === item.id) {
                    <p>Delivery may already have occurred. Retrying can send a duplicate email.</p>
                    <button type="button" (click)="retry(item)" [disabled]="retryingId() !== null">Confirm retry</button>
                    <button type="button" (click)="confirming.set(null)" [disabled]="retryingId() !== null">Cancel</button>
                  } @else {
                    <button type="button" (click)="confirming.set(item)"
                      [disabled]="retryingId() !== null || needsRefresh()">Retry failed email</button>
                  }
                }
              </td>
            </tr>
          } @empty {
            <tr><td colspan="8">No notifications match these filters.</td></tr>
          }
        </tbody>
      </table>
      <p>{{ page.totalElements }} notification(s) · Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0">Previous</button>
      <button type="button" (click)="changePage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next</button>
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminNotificationsComponent implements OnInit {
  private readonly notifications = inject(AdminNotificationService);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;
  private filters: NotificationFilters = { status: '', from: '', to: '' };
  private page = 0;
  readonly result = signal<NotificationPage | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly confirming = signal<AdminNotification | null>(null);
  readonly retryingId = signal<number | null>(null);
  readonly needsRefresh = signal(false);

  constructor() {
    this.destroyRef.onDestroy(() => this.request?.unsubscribe());
  }

  ngOnInit(): void { this.load(); }

  apply(status: string, from: string, to: string): void {
    const parsed = STATUSES.find(value => value === status);
    if (parsed === undefined || (from && to && from > to)) {
      this.error.set('Enter valid filters and a valid UTC date range.');
      return;
    }
    this.filters = { status: parsed, from, to };
    this.page = 0;
    this.message.set(null);
    this.load();
  }

  changePage(page: number): void {
    if (page < 0 || !this.result() || page >= this.result()!.totalPages) return;
    this.page = page;
    this.load();
  }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.confirming.set(null);
    this.request = this.notifications.list(this.filters, this.page).subscribe({
      next: result => {
        if (result.items.length === 0 && result.page > 0) {
          this.page = Math.max(0, result.totalPages - 1);
          this.load();
          return;
        }
        this.result.set(result);
        this.needsRefresh.set(false);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load notifications. Please retry.');
      },
    });
  }

  retry(item: AdminNotification): void {
    if (this.retryingId() !== null || this.needsRefresh() || item.status !== 'FAILED'
      || this.confirming()?.id !== item.id || this.confirming()?.retryGeneration !== item.retryGeneration) return;
    this.error.set(null);
    this.message.set(null);
    this.retryingId.set(item.id);
    this.notifications.retry(item.id, item.retryGeneration).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.retryingId.set(null)),
    ).subscribe({
      next: () => {
        this.message.set('Notification queued for retry.');
        this.load();
      },
      error: err => {
        this.confirming.set(null);
        this.needsRefresh.set(true);
        this.error.set(err.status === 409 || err.status === 404
          ? 'Notification changed or no longer exists. Refresh before retrying.'
          : 'Could not retry the notification. Please refresh before trying again.');
      },
    });
  }
}
