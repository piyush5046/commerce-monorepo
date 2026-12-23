import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize, Observable, Subscription } from 'rxjs';
import { MoneyPipe } from '../services/money.pipe';
import { ReturnRequestResponse, ReturnStatus } from '../models/order.model';
import { AdminReturnQueueItem, AdminReturnQueuePage } from '../models/admin-return-queue.model';
import { OrderService } from '../services/order.service';

const RETURN_STATUSES: ReturnStatus[] = [
  'REQUESTED', 'APPROVED', 'IN_TRANSIT', 'RECEIVED', 'REJECTED',
  'REFUND_PENDING', 'REFUNDED', 'REFUND_FAILED',
];

@Component({
  selector: 'app-admin-returns',
  standalone: true,
  imports: [DatePipe, MoneyPipe, RouterLink],
  template: `
    <h2>Returns work queue</h2>
    <p>Review and process returns in oldest-requested-first order.</p>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (result(); as page) {
      <div>
        <button type="button" (click)="applyStatus('REQUESTED')">
          Awaiting review: {{ page.counts['REQUESTED'] ?? 0 }}
        </button>
        <button type="button" (click)="applyStatus('IN_TRANSIT')">
          In transit: {{ page.counts['IN_TRANSIT'] ?? 0 }}
        </button>
        <button type="button" (click)="applyStatus('RECEIVED')">
          Awaiting inspection: {{ page.counts['RECEIVED'] ?? 0 }}
        </button>
        <strong role="status">Overdue returns: {{ page.overdueCount }}</strong>
      </div>
    }
    <label>
      Filter by status
      <select #status [value]="filter()" (change)="applyStatus(status.value)">
        <option value="">All returns</option>
        @for (returnStatus of statuses; track returnStatus) {
          <option [value]="returnStatus">{{ returnStatus.replace('_', ' ') }}</option>
        }
      </select>
    </label>
    @if (loading()) {
      <p>Loading returns...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading returns</button>
    } @else if (result(); as page) {
      <table border="1" cellpadding="8">
        <thead>
          <tr>
            <th>Requested</th>
            <th>Order</th>
            <th>Customer</th>
            <th>Status</th>
            <th>SLA</th>
            <th>Return details</th>
            <th>Refund</th>
            <th>Action</th>
          </tr>
        </thead>
        <tbody>
          @for (item of page.items; track item.returnRequest.id) {
            <tr>
              <td>{{ item.returnRequest.requestedAt | date:'medium' }}</td>
              <td>
                <a [routerLink]="['/orders', item.orderId, 'receipt']">{{ item.orderNumber }}</a>
              </td>
              <td>
                {{ item.customerName || item.customerEmail || 'Guest customer' }}
                @if (item.customerEmail && item.customerName !== item.customerEmail) {
                  <br />{{ item.customerEmail }}
                }
              </td>
              <td>
                <strong>{{ item.returnRequest.status }}</strong>
                @if (item.returnRequest.receivedAt) {
                  <br />Received {{ item.returnRequest.receivedAt | date:'short' }}
                }
              </td>
              <td>
                @if (item.slaOverdue) {
                  <strong style="color:#b91c1c">Overdue</strong>
                  @if (item.slaDueAt) {
                    <br />Due {{ item.slaDueAt | date:'short' }}
                  }
                } @else if (item.slaDueAt) {
                  Due {{ item.slaDueAt | date:'short' }}
                } @else if (item.returnRequest.status === 'IN_TRANSIT') {
                  Start time unavailable
                } @else {
                  —
                }
              </td>
              <td>
                {{ item.returnRequest.reason }}
                <ul>
                  @for (returnedItem of item.returnRequest.items; track returnedItem.orderItemId) {
                    <li>{{ returnedItem.productName }} ({{ returnedItem.sku }}) × {{ returnedItem.quantity }}</li>
                  }
                </ul>
                @if (item.returnRequest.returnCarrier && item.returnRequest.returnTrackingNumber) {
                  {{ item.returnRequest.returnCarrier }} · {{ item.returnRequest.returnTrackingNumber }}
                  @if (item.returnRequest.returnTrackingUrl) {
                    · <a [href]="item.returnRequest.returnTrackingUrl"
                      target="_blank" rel="noopener noreferrer">Track return</a>
                  }
                }
                @if (item.returnRequest.adminNote) {
                  <br />Admin note: {{ item.returnRequest.adminNote }}
                }
              </td>
              <td>{{ item.returnRequest.refundAmount | money:item.currency }}</td>
              <td>
                @if (item.returnRequest.status === 'REQUESTED') {
                  <label>
                    Admin note
                    <textarea #adminNote maxlength="1000" [disabled]="actionId() !== null"></textarea>
                  </label>
                  <button type="button" [disabled]="actionId() !== null"
                    (click)="review(item, 'APPROVE', adminNote.value)">
                    Approve
                  </button>
                  <button type="button" [disabled]="actionId() !== null"
                    (click)="review(item, 'REJECT', adminNote.value)">
                    Reject
                  </button>
                } @else if (item.returnRequest.status === 'APPROVED'
                    || item.returnRequest.status === 'IN_TRANSIT') {
                  <button type="button" [disabled]="actionId() !== null" (click)="confirmReceipt(item)">
                    {{ actionId() === item.returnRequest.id ? 'Saving...' : 'Confirm receipt' }}
                  </button>
                } @else if (item.returnRequest.status === 'RECEIVED') {
                  <button type="button" [disabled]="actionId() !== null" (click)="inspectAndRefund(item)">
                    {{ actionId() === item.returnRequest.id ? 'Saving...' : 'Inspect & refund' }}
                  </button>
                } @else {
                  No action needed
                }
              </td>
            </tr>
          } @empty {
            <tr><td colspan="8">No returns match this filter.</td></tr>
          }
        </tbody>
      </table>
      <p>{{ page.totalElements }} return(s) · Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0">Previous</button>
      <button type="button" (click)="changePage(page.page + 1)"
        [disabled]="page.page + 1 >= page.totalPages">Next</button>
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminReturnsComponent implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);
  private loadRequest?: Subscription;
  private page = 0;
  readonly statuses = RETURN_STATUSES;
  readonly filter = signal<ReturnStatus | ''>('');
  readonly result = signal<AdminReturnQueuePage | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly actionId = signal<number | null>(null);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  applyStatus(value: string): void {
    const status = RETURN_STATUSES.find(candidate => candidate === value);
    if (value !== '' && status === undefined) {
      this.error.set('Select a valid return status.');
      return;
    }
    this.filter.set(status ?? '');
    this.page = 0;
    this.message.set(null);
    this.load();
  }

  changePage(page: number): void {
    const result = this.result();
    if (!result || page < 0 || page >= result.totalPages) return;
    this.page = page;
    this.load();
  }

  load(): void {
    this.loadRequest?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.loadRequest = this.orderService.listAdminReturns(this.filter(), this.page).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: result => {
        if (result.items.length === 0 && result.page > 0) {
          this.page = Math.max(0, result.totalPages - 1);
          this.load();
          return;
        }
        this.result.set(result);
      },
      error: () => {
        this.loadFailed.set(true);
        this.error.set('Could not load returns. Please retry.');
      },
    });
  }

  review(item: AdminReturnQueueItem, decision: 'APPROVE' | 'REJECT', adminNote: string): void {
    this.runAction(
      item,
      this.orderService.reviewReturn(item.orderId, item.returnRequest.id, decision, adminNote),
      `Return #${item.returnRequest.id} ${decision === 'APPROVE' ? 'approved' : 'rejected'}.`,
    );
  }

  confirmReceipt(item: AdminReturnQueueItem): void {
    this.runAction(
      item,
      this.orderService.confirmReturnReceived(item.orderId, item.returnRequest.id),
      `Receipt confirmed for return #${item.returnRequest.id}.`,
    );
  }

  inspectAndRefund(item: AdminReturnQueueItem): void {
    this.runAction(
      item,
      this.orderService.receiveAndInspectReturn(item.orderId, item.returnRequest.id),
      `Inspection completed for return #${item.returnRequest.id}.`,
    );
  }

  private runAction(
    item: AdminReturnQueueItem,
    action: Observable<ReturnRequestResponse>,
    successMessage: string,
  ): void {
    if (this.actionId() !== null) return;
    this.actionId.set(item.returnRequest.id);
    this.error.set(null);
    this.message.set(null);
    action.pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.actionId.set(null)),
    ).subscribe({
      next: () => {
        this.message.set(successMessage);
        this.load();
      },
      error: err => {
        this.error.set(err.status === 409
          ? 'This return changed or was already processed. Refresh the queue.'
          : err.error?.message ?? 'Could not update this return. Please retry.');
      },
    });
  }
}
