import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, Input, OnChanges, OnDestroy, signal, SimpleChanges } from '@angular/core';
import { forkJoin, Subscription } from 'rxjs';
import { PurchaseInvoice, PurchaseInvoiceReconciliationLine, PurchaseInvoiceRequest, PurchaseOrder, PurchaseOrderLine, PurchasePage } from '../models/purchase-order.model';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { estimate, validCosts } from './purchase-order-costs';

interface InvoiceDraftLine {
  orderLineId: number;
  quantity: string;
  unitCost: string;
}

@Component({
  selector: 'app-purchase-order-invoices',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h4>Supplier invoice reconciliation</h4>
    <p>Invoices are internal records only. Subtotals exclude tax, shipping and fees; recording or voiding
      an invoice does not change stock, inventory valuation or payments. Check history before recording
      an invoice if a previous attempt could not be confirmed.</p>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (loading()) {
      <p>Loading invoices and reconciliation...</p>
    } @else if (loadError()) {
      <p role="alert">Could not load invoice history and reconciliation.
        <button type="button" (click)="load(pageNumber())">Retry</button></p>
    } @else if (history(); as result) {
      <h5>Quantities across active invoices</h5>
      <p>Counts are compared with current receipts and ordered quantities. Over-invoicing is allowed and flagged.</p>
      <table border="1" cellpadding="6">
        <thead><tr><th>SKU</th><th>Ordered</th><th>Received</th><th>Invoiced</th><th>Received, not invoiced</th><th>Warnings</th></tr></thead>
        <tbody>
          @for (line of reconciliation(); track line.orderLineId) {
            <tr><td>{{ line.sku }}</td><td>{{ line.orderedQuantity }}</td><td>{{ line.receivedQuantity }}</td>
              <td>{{ line.invoicedQuantity }}</td><td>{{ line.uninvoicedReceivedQuantity }}</td>
              <td>@if (line.exceedsReceived) { <strong>More invoiced than received. </strong> }
                @if (line.exceedsOrdered) { <strong>More invoiced than ordered.</strong> }</td></tr>
          }
        </tbody>
      </table>
      <h5>Invoice history</h5>
      @for (invoice of result.items; track invoice.id) {
        <section>
          <p><strong>{{ invoice.invoiceNumber }}</strong> · {{ invoice.invoiceDate }} ·
            {{ invoice.currency }} {{ invoice.subtotal }} merchandise subtotal · recorded by {{ invoice.recordedBy }}
            at {{ invoice.recordedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC
            @if (invoice.voidedAt) {
              · <strong>Voided</strong> by {{ invoice.voidedBy }} at
              {{ invoice.voidedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC: {{ invoice.voidReason }}
            }
          </p>
          <ul>
            @for (line of invoice.lines; track line.orderLineId) {
              <li>{{ line.sku }} · {{ line.quantity }} × {{ invoice.currency }} {{ line.unitCost }} =
                {{ invoice.currency }} {{ line.lineSubtotal }} · estimated unit cost:
                {{ line.estimatedUnitCost ?? 'unknown' }} {{ order.costCurrency ?? '' }} · {{ comparison(line.comparison) }}</li>
            }
          </ul>
          @if (!invoice.voidedAt) {
            @if (voidingId() === invoice.id) {
              <label>Reason for voiding {{ invoice.invoiceNumber }}
                <input #reason maxlength="500" [value]="voidReason()" (input)="voidReason.set(reason.value)"
                  [disabled]="saving()" />
              </label>
              <button type="button" (click)="voidInvoice(invoice)" [disabled]="saving()">Confirm void</button>
              <button type="button" (click)="voidingId.set(null)" [disabled]="saving()">Keep invoice</button>
            } @else {
              <button type="button" (click)="startVoid(invoice)" [disabled]="saving() || !!pending() || !!storageProblem()">
                Void invoice {{ invoice.invoiceNumber }}</button>
            }
          }
        </section>
      } @empty { <p>No invoices recorded.</p> }
      <p>Page {{ result.totalPages ? result.page + 1 : 0 }} of {{ result.totalPages }}</p>
      <button type="button" (click)="load(result.page - 1)" [disabled]="saving() || result.page === 0">Previous invoices</button>
      <button type="button" (click)="load(result.page + 1)"
        [disabled]="saving() || result.page + 1 >= result.totalPages">Next invoices</button>
      <button type="button" (click)="load(result.page)" [disabled]="saving()">Refresh invoices</button>
    }

    @if (pending(); as saved) {
      <p role="alert">The outcome for invoice {{ saved.invoiceNumber }} is not confirmed. Retry the exact saved
        request, or inspect invoice history before discarding it. The request is retained in this browser tab.</p>
      <button type="button" (click)="retry()" [disabled]="saving()">Retry same invoice</button>
      <button type="button" (click)="discardPending()" [disabled]="saving()">Discard pending invoice after checking history</button>
    } @else if (storageProblem()) {
      <p role="alert">{{ storageProblem() }} Check invoice history before clearing any saved request.</p>
      <button type="button" (click)="discardPending()" [disabled]="saving()">Clear saved request after checking history</button>
    }
    <h5>Record invoice</h5>
    <p>Use a unique invoice number for this purchase order. Leave quantity and unit cost blank for lines not on this invoice.</p>
    <form (submit)="$event.preventDefault(); record(number.value, date.value, currency.value, date.validity.valid)">
      <label>Invoice number <input #number required maxlength="100" [disabled]="saving() || !!pending() || !!storageProblem()" /></label>
      <label>Invoice date <input #date type="date" required min="1000-01-01" max="9999-12-31"
        [disabled]="saving() || !!pending() || !!storageProblem()" /></label>
      <label>Invoice currency <input #currency required maxlength="3" [value]="order.costCurrency ?? ''"
        [disabled]="saving() || !!pending() || !!storageProblem()" /></label>
      @for (line of order.lines; track line.id) {
        <p>{{ line.sku }} · {{ line.productName }}
          <label>Invoice quantity for {{ line.sku }} <input #quantity type="number" min="1" max="2147483647" step="1"
            [value]="draftValue(line.id).quantity" (input)="updateLine(line.id, 'quantity', quantity.value)"
            [disabled]="saving() || !!pending() || !!storageProblem()" /></label>
          <label>Actual unit cost for {{ line.sku }} <input #cost type="text" inputmode="decimal"
            [value]="draftValue(line.id).unitCost" (input)="updateLine(line.id, 'unitCost', cost.value)"
            [disabled]="saving() || !!pending() || !!storageProblem()" /></label>
        </p>
      }
      <p>Merchandise subtotal: {{ draftSubtotal() ?? 'Incomplete' }}</p>
      <button type="submit" [disabled]="saving() || !!pending() || !!storageProblem()">Record invoice</button>
    </form>
  `,
})
export class PurchaseOrderInvoicesComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) order!: PurchaseOrder;
  private readonly orders = inject(PurchaseOrderService);
  private reads?: Subscription;
  private write?: Subscription;
  readonly history = signal<PurchasePage<PurchaseInvoice> | null>(null);
  readonly reconciliation = signal<PurchaseInvoiceReconciliationLine[]>([]);
  readonly loading = signal(false);
  readonly loadError = signal(false);
  readonly pageNumber = signal(0);
  readonly saving = signal(false);
  readonly pending = signal<PurchaseInvoiceRequest | null>(null);
  readonly storageProblem = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly voidingId = signal<number | null>(null);
  readonly voidReason = signal('');
  readonly draft = signal<InvoiceDraftLine[]>([]);

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['order'] && changes['order'].previousValue?.id !== this.order.id) {
      this.reads?.unsubscribe();
      this.write?.unsubscribe();
      this.saving.set(false);
      this.history.set(null);
      this.voidingId.set(null);
      this.error.set(null);
      this.message.set(null);
      this.draft.set(this.order.lines.map(line => ({ orderLineId: line.id, quantity: '', unitCost: '' })));
      this.restorePending();
      this.load(0);
    } else if (changes['order'] && this.order.lines.some(line =>
      changes['order'].previousValue?.lines.find((previous: PurchaseOrderLine) => previous.id === line.id)
        ?.receivedQuantity !== line.receivedQuantity)) {
      this.load(this.pageNumber());
    }
  }

  ngOnDestroy(): void {
    this.reads?.unsubscribe();
    this.write?.unsubscribe();
  }

  load(page: number): void {
    if (page < 0) return;
    this.reads?.unsubscribe();
    this.pageNumber.set(page);
    this.loading.set(true);
    this.loadError.set(false);
    this.reads = forkJoin({
      history: this.orders.invoices(this.order.id, page),
      reconciliation: this.orders.invoiceReconciliation(this.order.id),
    }).subscribe({
      next: result => {
        this.history.set(result.history);
        this.reconciliation.set(result.reconciliation);
        this.loading.set(false);
      },
      error: () => { this.loadError.set(true); this.loading.set(false); },
    });
  }

  draftValue(id: number): InvoiceDraftLine {
    return this.draft().find(line => line.orderLineId === id)!;
  }

  updateLine(id: number, field: 'quantity' | 'unitCost', value: string): void {
    this.draft.update(lines => lines.map(line => line.orderLineId === id ? { ...line, [field]: value } : line));
  }

  draftSubtotal(): string | null {
    const lines = this.draft().filter(line => line.quantity.trim() || line.unitCost.trim());
    return estimate(lines.map(line => ({ quantity: Number(line.quantity), unitCost: line.unitCost })));
  }

  record(rawNumber: string, date: string, rawCurrency: string, validDate: boolean): void {
    if (this.saving() || this.pending() || this.storageProblem()) return;
    const number = rawNumber.trim();
    const currency = rawCurrency.trim().toUpperCase();
    const lines = this.draft().filter(line => line.quantity.trim() || line.unitCost.trim());
    const validLines = lines.length > 0 && lines.every(line => /^[1-9]\d*$/.test(line.quantity)
      && Number(line.quantity) <= 2147483647 && line.unitCost.trim() !== '');
    if (!number || number.length > 100 || /[\u0000-\u001f\u007f-\u009f]/.test(number)
      || !date || !validDate || !/^[A-Z]{3}$/.test(currency) || !validLines
      || !validCosts(currency, lines.map(line => ({ quantity: Number(line.quantity), unitCost: line.unitCost })))) {
      this.error.set('Enter an invoice number, valid date, three-letter two-decimal currency, and at least one whole quantity with a valid unit cost.');
      return;
    }
    if (!globalThis.crypto?.randomUUID) {
      this.error.set('A secure browser context is required to record invoices.');
      return;
    }
    const request: PurchaseInvoiceRequest = {
      requestKey: crypto.randomUUID(), invoiceNumber: number, invoiceDate: date, currency,
      lines: lines.map(line => ({ orderLineId: line.orderLineId, quantity: Number(line.quantity), unitCost: line.unitCost.trim() })),
    };
    try {
      sessionStorage.setItem(this.storageKey(), JSON.stringify(request));
    } catch {
      this.storageProblem.set('Could not save the pending request in this browser tab; no invoice was sent.');
      return;
    }
    this.pending.set(request);
    this.retry();
  }

  retry(): void {
    const request = this.pending();
    if (!request || this.saving()) return;
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.write = this.orders.recordInvoice(this.order.id, request).subscribe({
      next: invoice => {
        this.saving.set(false);
        try {
          sessionStorage.removeItem(this.storageKey());
          this.pending.set(null);
          this.message.set(invoice.voidedAt ? 'This request was already recorded and subsequently voided.' : 'Invoice recorded.');
          this.draft.set(this.order.lines.map(line => ({ orderLineId: line.id, quantity: '', unitCost: '' })));
        } catch {
          this.error.set('Invoice response received, but the saved retry could not be cleared. Retry or check history before discarding.');
        }
        this.load(0);
      },
      error: (failure: HttpErrorResponse) => {
        this.saving.set(false);
        this.error.set(failure.status === 409
          ? 'Invoice conflict: the number may already be active or the request key may have different details. Inspect history before discarding.'
          : failure.status === 400
            ? 'The invoice details were rejected. Check the date, currency, quantities and costs; inspect history before discarding.'
            : 'Could not confirm the invoice. Retry the same request or inspect history before discarding it.');
      },
    });
  }

  discardPending(): void {
    if (this.saving()) return;
    try {
      sessionStorage.removeItem(this.storageKey());
      this.pending.set(null);
      this.storageProblem.set(null);
      this.error.set(null);
      this.load(0);
    } catch {
      this.storageProblem.set('Could not clear the saved request in this browser tab.');
    }
  }

  startVoid(invoice: PurchaseInvoice): void {
    this.voidingId.set(invoice.id);
    this.voidReason.set('');
    this.error.set(null);
  }

  voidInvoice(invoice: PurchaseInvoice): void {
    const reason = this.voidReason().trim();
    if (this.saving() || this.voidingId() !== invoice.id) return;
    if (!reason || reason.length > 500) {
      this.error.set('Enter a void reason of up to 500 characters.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.write = this.orders.voidInvoice(this.order.id, invoice.id, reason).subscribe({
      next: () => {
        this.saving.set(false);
        this.voidingId.set(null);
        this.message.set('Invoice voided; its history is retained.');
        this.load(this.pageNumber());
      },
      error: () => {
        this.saving.set(false);
        this.error.set('Could not confirm the void. Retry with the same reason or refresh invoice history.');
      },
    });
  }

  comparison(value: PurchaseInvoice['lines'][number]['comparison']): string {
    switch (value) {
      case 'ABOVE': return 'Above estimate';
      case 'BELOW': return 'Below estimate';
      case 'MATCH': return 'Matches estimate';
      case 'CURRENCY_MISMATCH': return 'Currency differs; no conversion';
      case 'UNKNOWN': return 'Estimate or currency unknown';
    }
  }

  private storageKey(): string {
    return `purchase-order-invoice-pending-${this.order.id}`;
  }

  private restorePending(): void {
    this.pending.set(null);
    this.storageProblem.set(null);
    try {
      const saved = sessionStorage.getItem(this.storageKey());
      if (saved === null) return;
      const value: unknown = JSON.parse(saved);
      if (!this.isRequest(value)) {
        this.storageProblem.set('The saved invoice request is invalid and cannot be retried.');
        return;
      }
      this.pending.set(value);
    } catch {
      this.storageProblem.set('Could not read the saved invoice request in this browser tab.');
    }
  }

  private isRequest(value: unknown): value is PurchaseInvoiceRequest {
    if (typeof value !== 'object' || value === null) return false;
    const request = value as Partial<PurchaseInvoiceRequest>;
    return typeof request.requestKey === 'string' && typeof request.invoiceNumber === 'string'
      && typeof request.invoiceDate === 'string' && typeof request.currency === 'string'
      && Array.isArray(request.lines) && request.lines.length > 0 && request.lines.length <= 50
      && request.lines.every(line => line !== null && typeof line === 'object'
        && Number.isSafeInteger(line.orderLineId) && Number.isInteger(line.quantity)
        && line.quantity > 0 && line.quantity <= 2147483647 && typeof line.unitCost === 'string');
  }
}
