import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import {
  AdminShipmentException,
  AdminShipmentExceptionPage,
  AdminShipmentExceptionService,
  ShipmentExceptionFilter,
} from '../services/admin-shipment-exception.service';

@Component({
  selector: 'app-admin-shipment-exceptions',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h2>Shipment exceptions</h2>
    <p>Review delivery exceptions and record how each issue was handled.</p>
    <label>
      Resolution status
      <select #status [value]="filter()" (change)="apply(status.value)">
        <option value="OPEN">Open</option>
        <option value="RESOLVED">Resolved</option>
      </select>
    </label>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (loading()) {
      <p>Loading shipment exceptions...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading exceptions</button>
    } @else if (result(); as page) {
      <table border="1" cellpadding="8">
        <thead>
          <tr>
            <th>Exception time</th>
            <th>Order</th>
            <th>Shipment</th>
            <th>Location</th>
            <th>Resolution</th>
            <th>Action</th>
          </tr>
        </thead>
        <tbody>
          @for (item of page.items; track item.id) {
            <tr>
              <td>{{ item.occurredAt | date:'medium' }}</td>
              <td>{{ item.orderNumber }}</td>
              <td>
                {{ item.carrier }} · {{ item.trackingNumber }}
                @if (item.trackingUrl) {
                  <br /><a [href]="item.trackingUrl" target="_blank" rel="noopener noreferrer">Track with carrier</a>
                }
              </td>
              <td>{{ item.location || 'Not provided' }}</td>
              <td>
                @if (item.resolvedAt) {
                  <strong>Resolved</strong><br />
                  {{ item.resolutionNote }}<br />
                  {{ item.resolvedBy }} · {{ item.resolvedAt | date:'medium' }}
                } @else {
                  Open
                }
              </td>
              <td>
                @if (!item.resolvedAt) {
                  <label>
                    Resolution notes
                    <textarea #note maxlength="1000" [disabled]="resolvingId() !== null"></textarea>
                  </label>
                  <button type="button" (click)="resolve(item, note.value)"
                    [disabled]="resolvingId() !== null || !note.value.trim()">
                    {{ resolvingId() === item.id ? 'Saving...' : 'Mark resolved' }}
                  </button>
                }
              </td>
            </tr>
          } @empty {
            <tr><td colspan="6">No {{ filter().toLowerCase() }} shipment exceptions.</td></tr>
          }
        </tbody>
      </table>
      <p>{{ page.totalElements }} exception(s) · Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0">Previous</button>
      <button type="button" (click)="changePage(page.page + 1)"
        [disabled]="page.page + 1 >= page.totalPages">Next</button>
      <button type="button" (click)="load()">Refresh</button>
    }
  `,
})
export class AdminShipmentExceptionsComponent implements OnInit {
  private readonly exceptions = inject(AdminShipmentExceptionService);
  private readonly destroyRef = inject(DestroyRef);
  private loadRequest?: Subscription;
  private page = 0;
  readonly filter = signal<ShipmentExceptionFilter>('OPEN');
  readonly result = signal<AdminShipmentExceptionPage | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly resolvingId = signal<number | null>(null);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void { this.load(); }

  apply(status: string): void {
    if (status !== 'OPEN' && status !== 'RESOLVED') {
      this.error.set('Select a valid resolution status.');
      return;
    }
    this.filter.set(status);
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
    this.loadRequest = this.exceptions.list(this.filter(), this.page).pipe(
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
        this.error.set('Could not load shipment exceptions. Please retry.');
      },
    });
  }

  resolve(item: AdminShipmentException, resolutionNote: string): void {
    if (this.resolvingId() !== null || item.resolvedAt) return;
    const note = resolutionNote.trim();
    if (!note) {
      this.error.set('Enter resolution notes before closing this exception.');
      return;
    }
    this.resolvingId.set(item.id);
    this.error.set(null);
    this.message.set(null);
    this.exceptions.resolve(item.id, note).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.resolvingId.set(null)),
    ).subscribe({
      next: () => {
        this.message.set(`Shipment exception for ${item.orderNumber} marked resolved.`);
        this.load();
      },
      error: err => {
        this.error.set(err.status === 409
          ? 'This exception changed or was already resolved. Refresh the queue.'
          : 'Could not resolve this exception. Please retry.');
      },
    });
  }
}
