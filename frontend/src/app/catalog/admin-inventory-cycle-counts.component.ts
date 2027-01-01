import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subscription } from 'rxjs';
import { CreateCycleCount, CycleCount, CycleCountLine, CycleCountPage } from '../models/inventory-cycle-count.model';
import { InventoryItem, InventoryPage } from '../models/product.model';
import { InventoryCycleCountService } from '../services/inventory-cycle-count.service';
import { ProductService } from '../services/product.service';

@Component({
  selector: 'app-admin-inventory-cycle-counts',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <h2>Inventory cycle counts</h2>
    <p><a routerLink="/admin/inventory">Back to inventory</a> ·
      <a routerLink="/admin/inventory/history">Movement history</a></p>
    <p>Count only <strong>sellable, unreserved units</strong>. Exclude units reserved for orders,
      packed units, damaged or otherwise unsellable stock. The system already deducts reservations.</p>
    <p>Start each SKU immediately before counting. Recording a count does not change stock;
      an administrator must review and approve it. If stock changes after starting, restart and recount.</p>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }

    <h3>Create a count session</h3>
    <form (submit)="$event.preventDefault(); search(searchInput.value)">
      <label>Find SKU or product <input #searchInput type="search" maxlength="100" [value]="query()" /></label>
      <button type="submit" [disabled]="busy() || !!pendingCreate()">Search</button>
    </form>
    @if (inventoryLoading()) { <p>Loading inventory...</p> }
    @else if (inventoryError()) {
      <p role="alert">Could not load inventory. <button type="button" (click)="loadInventory()">Retry</button></p>
    } @else if (inventory(); as page) {
      <table border="1" cellpadding="6">
        <thead><tr><th>Select</th><th>SKU</th><th>Product / option</th><th>Available stock</th></tr></thead>
        <tbody>
          @for (item of page.items; track item.id) {
            <tr><td><input #check type="checkbox" [checked]="selected().has(item.id)"
              [attr.aria-label]="'Select ' + item.sku" [disabled]="busy() || !!pendingCreate()"
              (change)="select(item, check.checked); check.checked = selected().has(item.id)" /></td>
              <td>{{ item.sku }}</td><td>{{ item.name }} / {{ item.size || '—' }} / {{ item.color || '—' }}</td>
              <td>{{ item.stockQuantity }}</td></tr>
          } @empty { <tr><td colspan="4">No matching SKUs.</td></tr> }
        </tbody>
      </table>
      <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="inventoryPage(page.page - 1)"
        [disabled]="busy() || !!pendingCreate() || page.page === 0">Previous SKUs</button>
      <button type="button" (click)="inventoryPage(page.page + 1)"
        [disabled]="busy() || !!pendingCreate() || page.page + 1 >= page.totalPages">Next SKUs</button>
    }
    <p>{{ selected().size }} of 50 SKUs selected. Selections remain while paging.</p>
    @for (item of selected().values(); track item.id) {
      <span>{{ item.sku }} <button type="button" (click)="select(item, false)"
        [disabled]="busy() || !!pendingCreate()">Remove {{ item.sku }}</button> </span>
    }
    @if (pendingCreate()) {
      <p role="alert">Creation was not confirmed. Retry the same request, or check session history before discarding it.
        After leaving this page, check session history before creating another.</p>
      <button type="button" (click)="retryCreate()" [disabled]="busy()">Retry same session</button>
      <button type="button" (click)="discardCreate()" [disabled]="busy()">I checked history; discard request</button>
    } @else {
      <button type="button" (click)="create()" [disabled]="busy() || selected().size === 0">Create count session</button>
    }

    <h3>Count sessions</h3>
    @if (listLoading()) { <p>Loading count sessions...</p> }
    @else if (listError()) {
      <p role="alert">Could not load count sessions. <button type="button" (click)="loadList()">Retry</button></p>
    } @else if (sessions(); as page) {
      @for (session of page.items; track session.id) {
        <p>Session #{{ session.id }} · {{ session.closedAt ? 'Closed' : 'Open' }} ·
          {{ session.appliedCount }}/{{ session.lineCount }} approved ·
          {{ session.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC by {{ session.createdBy }}
          <button type="button" (click)="open(session.id)" [disabled]="busy()">View count #{{ session.id }}</button></p>
      } @empty { <p>No count sessions yet.</p> }
      <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="sessionPage(page.page - 1)" [disabled]="busy() || page.page === 0">Previous sessions</button>
      <button type="button" (click)="sessionPage(page.page + 1)"
        [disabled]="busy() || page.page + 1 >= page.totalPages">Next sessions</button>
      <button type="button" (click)="loadList()" [disabled]="busy()">Refresh sessions</button>
    }

    @if (detailLoading()) { <p>Loading count session...</p> }
    @else if (detailError()) {
      <p role="alert">Could not refresh the count. Changes are disabled until it can be reloaded.
        <button type="button" (click)="refreshDetail()">Retry count refresh</button></p>
    } @else if (detail(); as count) {
      <h3>Count session #{{ count.id }}</h3>
      <p>Created by {{ count.createdBy }} · {{ count.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.
        @if (count.closedAt) {
          Closed by {{ count.closedBy }} · {{ count.closedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.
        }
      </p>
      <button type="button" (click)="refreshDetail()" [disabled]="busy()">Refresh count</button>
      @for (line of count.lines; track line.id) {
        <section>
          <h4>{{ line.sku }} · {{ line.productName }} / {{ line.size || '—' }} / {{ line.color || '—' }}</h4>
          <p>Status: {{ line.status }} · Current available stock: {{ line.currentStock ?? 'SKU deleted' }}
            @if (line.baselineStock !== null) { · Stock at start: {{ line.baselineStock }} }
            @if (line.countedStock !== null) {
              · Counted: {{ line.countedStock }} · Variance: {{ line.variance! > 0 ? '+' : '' }}{{ line.variance }}
            }
          </p>
          @if (line.startedAt) {
            <p>Count started by {{ line.startedBy }} at {{ line.startedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.
              @if (line.countedAt) { Count recorded by {{ line.countedBy }} at {{ line.countedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC. }
            </p>
          }
          @if (line.appliedAt) {
            <p>Approved by {{ line.appliedBy }} at {{ line.appliedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.
              Reason: {{ line.adjustmentReason }}</p>
          } @else if (!count.closedAt) {
            @if (line.identityChanged) {
              <p role="alert">This SKU or option changed. Create a new session for the current SKU.</p>
            } @else if (line.stale) {
              <p role="alert">Stock changed since this count started. Restart and physically recount before approval.</p>
            }
            @if (line.currentStock === null) {
              <p role="alert">This SKU no longer exists and cannot be counted or adjusted.</p>
            } @else if (!line.identityChanged) {
              <button type="button" (click)="start(line)" [disabled]="busy()">
                {{ line.status === 'NEW' ? 'Start counting' : 'Restart and recount' }} {{ line.sku }}</button>
              @if (line.status !== 'NEW') {
                <p>Restarting discards any unapproved count and captures a new stock baseline.</p>
              }
              @if (line.status === 'COUNTING' && !line.stale) {
                <label>Counted sellable, unreserved quantity for {{ line.sku }}
                  <input #quantity type="number" min="0" max="2147483647" step="1" required [disabled]="busy()" />
                </label>
                <button type="button" (click)="record(line, quantity.valueAsNumber)" [disabled]="busy()">Record count</button>
              }
              @if (line.status === 'COUNTED' && !line.stale) {
                <label>Reason for approving {{ line.sku }}
                  <input #reason maxlength="500" required [disabled]="busy()" />
                </label>
                <button type="button" (click)="apply(line, reason.value)" [disabled]="busy()">Approve and adjust stock</button>
              }
            }
          }
        </section>
      }
      @if (!count.closedAt) {
        @if (confirmClose()) {
          <p>Close this session? All incomplete counts will be abandoned; approved adjustments remain.</p>
          <button type="button" (click)="close()" [disabled]="busy()">Confirm close session</button>
          <button type="button" (click)="confirmClose.set(false)" [disabled]="busy()">Keep session open</button>
        } @else {
          <button type="button" (click)="confirmClose.set(true)" [disabled]="busy()">Close session</button>
        }
      }
    }
  `,
})
export class AdminInventoryCycleCountsComponent implements OnInit, OnDestroy {
  private readonly products = inject(ProductService);
  private readonly counts = inject(InventoryCycleCountService);
  private readonly route = inject(ActivatedRoute);
  private inventoryRequest?: Subscription;
  private listRequest?: Subscription;
  private detailRequest?: Subscription;
  private writeRequest?: Subscription;
  private inventoryPageNumber = 0;
  private sessionPageNumber = 0;
  private selectedId: number | null = null;
  readonly query = signal('');
  readonly selected = signal<Map<number, InventoryItem>>(new Map());
  readonly inventory = signal<InventoryPage | null>(null);
  readonly inventoryLoading = signal(false);
  readonly inventoryError = signal(false);
  readonly sessions = signal<CycleCountPage | null>(null);
  readonly listLoading = signal(false);
  readonly listError = signal(false);
  readonly detail = signal<CycleCount | null>(null);
  readonly detailLoading = signal(false);
  readonly detailError = signal(false);
  readonly busy = signal(false);
  readonly pendingCreate = signal<CreateCycleCount | null>(null);
  readonly confirmClose = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    this.loadInventory();
    this.loadList();
    const countId = this.route.snapshot.queryParamMap.get('countId');
    if (countId && /^[1-9]\d*$/.test(countId) && Number.isSafeInteger(Number(countId))) {
      this.open(Number(countId));
    } else if (countId) this.error.set('Invalid cycle count ID.');
  }

  ngOnDestroy(): void {
    this.inventoryRequest?.unsubscribe();
    this.listRequest?.unsubscribe();
    this.detailRequest?.unsubscribe();
    this.writeRequest?.unsubscribe();
  }

  search(value: string): void {
    this.query.set(value.trim());
    this.inventoryPageNumber = 0;
    this.loadInventory();
  }

  inventoryPage(page: number): void { this.inventoryPageNumber = page; this.loadInventory(); }
  sessionPage(page: number): void { this.sessionPageNumber = page; this.loadList(); }

  loadInventory(): void {
    this.inventoryRequest?.unsubscribe();
    this.inventoryLoading.set(true);
    this.inventoryError.set(false);
    this.inventoryRequest = this.products.getInventory('all', 5, this.query(), this.inventoryPageNumber).subscribe({
      next: result => { this.inventory.set(result); this.inventoryLoading.set(false); },
      error: () => { this.inventoryError.set(true); this.inventoryLoading.set(false); },
    });
  }

  loadList(): void {
    this.listRequest?.unsubscribe();
    this.listLoading.set(true);
    this.listError.set(false);
    this.listRequest = this.counts.list(this.sessionPageNumber).subscribe({
      next: result => { this.sessions.set(result); this.listLoading.set(false); },
      error: () => { this.listError.set(true); this.listLoading.set(false); },
    });
  }

  select(item: InventoryItem, checked: boolean): void {
    if (this.busy() || this.pendingCreate()) return;
    const next = new Map(this.selected());
    if (!checked) next.delete(item.id);
    else if (next.size < 50 || next.has(item.id)) next.set(item.id, item);
    else { this.error.set('Select at most 50 SKUs for one session.'); return; }
    this.error.set(null);
    this.selected.set(next);
  }

  create(): void {
    if (this.busy() || this.pendingCreate() || this.selected().size === 0) return;
    if (!globalThis.crypto?.randomUUID) {
      this.error.set('A secure browser context is required to create a cycle count.');
      return;
    }
    this.pendingCreate.set({ requestKey: crypto.randomUUID(), productIds: [...this.selected().keys()] });
    this.retryCreate();
  }

  retryCreate(): void {
    const request = this.pendingCreate();
    if (!request || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    this.writeRequest = this.counts.create(request).subscribe({
      next: count => {
        this.busy.set(false);
        this.pendingCreate.set(null);
        this.selected.set(new Map());
        this.detailRequest?.unsubscribe();
        this.detailLoading.set(false);
        this.selectedId = count.id;
        this.detail.set(count);
        this.detailError.set(false);
        this.message.set('Count session created. Start each SKU before counting.');
        this.sessionPageNumber = 0;
        this.loadList();
      },
      error: () => {
        this.busy.set(false);
        this.error.set('Could not confirm session creation. Retry the same request or inspect history.');
        this.loadList();
      },
    });
  }

  discardCreate(): void {
    if (!this.busy()) this.pendingCreate.set(null);
  }

  open(id: number): void {
    if (this.busy()) return;
    this.selectedId = id;
    this.confirmClose.set(false);
    this.refreshDetail();
  }

  refreshDetail(): void {
    if (this.selectedId === null || this.busy()) return;
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(true);
    this.detailError.set(false);
    this.detailRequest = this.counts.get(this.selectedId).subscribe({
      next: result => { this.detail.set(result); this.detailLoading.set(false); },
      error: () => { this.detailError.set(true); this.detailLoading.set(false); },
    });
  }

  start(line: CycleCountLine): void {
    const count = this.detail();
    if (!count || count.closedAt || this.busy() || line.status === 'APPLIED' || line.identityChanged) return;
    this.write(this.counts.start(count.id, line.id, line.revision), 'Count started. Physically count this SKU now.');
  }

  record(line: CycleCountLine, quantity: number): void {
    const count = this.detail();
    if (!count || count.closedAt || this.busy() || line.status !== 'COUNTING' || line.stale || line.identityChanged) return;
    if (!Number.isInteger(quantity) || quantity < 0 || quantity > 2147483647) {
      this.error.set('Enter a nonnegative whole count up to 2147483647.');
      return;
    }
    this.write(this.counts.count(count.id, line.id, line.revision, quantity), 'Count recorded. Review before approval.');
  }

  apply(line: CycleCountLine, rawReason: string): void {
    const count = this.detail();
    if (!count || count.closedAt || this.busy() || line.status !== 'COUNTED' || line.stale || line.identityChanged) return;
    const reason = rawReason.trim();
    if (!reason || reason.length > 500) {
      this.error.set('Enter an approval reason of up to 500 characters.');
      return;
    }
    this.write(this.counts.apply(count.id, line.id, line.revision, reason), 'Count approved and stock updated.');
  }

  close(): void {
    const count = this.detail();
    if (!count || count.closedAt || this.busy() || !this.confirmClose()) return;
    this.write(this.counts.close(count.id), 'Count session closed; incomplete counts were abandoned.');
    this.confirmClose.set(false);
  }

  private write(request: Observable<CycleCount>, success: string): void {
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    this.writeRequest = request.subscribe({
      next: result => {
        this.busy.set(false);
        this.detail.set(result);
        this.message.set(success);
        this.loadList();
        this.loadInventory();
      },
      error: (failure: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(failure.status === 409
          ? 'Stock or count changed. Review the refreshed session and restart the count if needed.'
          : 'Could not confirm the action. Review the refreshed session before trying again.');
        this.refreshDetail();
        this.loadList();
      },
    });
  }
}
