import { DatePipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { forkJoin, Subscription } from 'rxjs';
import { InventoryItem, InventoryPage, PreferredSupplier } from '../models/product.model';
import { IncomingPurchaseOrder, PurchaseCostSuggestion, PurchaseOrder, PurchaseOrderFollowUp, PurchaseOrderLine, PurchaseOrderListFilter, PurchaseOrderSummary, PurchasePage, PurchaseReceipt, PurchaseReceiptRequest } from '../models/purchase-order.model';
import { ProductService } from '../services/product.service';
import { PurchaseOrderService } from '../services/purchase-order.service';
import { Supplier } from '../models/supplier.model';
import { SupplierPickerComponent } from './supplier-picker.component';
import { SupplierCostSuggestionComponent } from './supplier-cost-suggestion.component';
import { PurchaseOrderInvoicesComponent } from './purchase-order-invoices.component';
import { costValue, estimate, hasCosts, suggestionConflicts, validCosts } from './purchase-order-costs';

interface DraftLine {
  item: InventoryItem;
  quantity: number;
  unitCost: string;
}

@Component({
  selector: 'app-admin-purchase-orders',
  standalone: true,
  imports: [DatePipe, RouterLink, SupplierPickerComponent, SupplierCostSuggestionComponent, PurchaseOrderInvoicesComponent],
  template: `
    <h2>Purchase orders</h2>
    <p><a routerLink="/admin/inventory">Back to inventory</a> ·
      <a routerLink="/admin/purchase-orders/invoice-discrepancies">Invoice discrepancy queue</a></p>
    <p>Purchase orders are internal records; they are not sent to suppliers. Record each SKU received separately.</p>
    <p>Incoming amounts and suggestions are snapshots, not reservations. Check them before creating an order.</p>
    <p>Expected dates are estimates. Orders are overdue after their expected date in UTC.</p>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }

    <h3>Create purchase order</h3>
    <p><a routerLink="/admin/suppliers">Manage supplier directory</a></p>
    <app-supplier-picker [selected]="selectedSupplier()" [disabled]="saving() || !!pending()"
      (selectedChange)="selectedSupplier.set($event)" />
    <label>Supplier <input #supplier maxlength="200" [disabled]="saving() || !!selectedSupplier()" /></label>
    <label>Expected arrival (optional) <input #arrival type="date" min="1000-01-01" max="9999-12-31" [disabled]="saving()" /></label>
    <label>Cost currency (optional, e.g. USD)
      <input #currency maxlength="3" [value]="costCurrency()" (input)="costCurrency.set(currency.value)" [disabled]="saving()" />
    </label>
    <p>Optional estimates are snapshots only; they do not affect stock valuation or payments. Use a two-decimal currency.</p>
    <form (submit)="$event.preventDefault(); searchSkus(search.value)">
      <label>Find SKU or product <input #search type="search" maxlength="100" [value]="query()" /></label>
      <button type="submit">Search inventory</button>
    </form>
    @if (inventoryLoading()) {
      <p>Loading inventory...</p>
    } @else if (inventoryError()) {
      <p role="alert">Could not load inventory. <button type="button" (click)="loadInventory()">Retry</button></p>
    } @else if (inventory(); as page) {
      <table border="1" cellpadding="6">
        <thead><tr><th>SKU</th><th>Product / option</th><th>Stock / incoming</th><th>Order quantity</th></tr></thead>
        <tbody>
          @for (item of page.items; track item.id) {
            <tr>
              <td>{{ item.sku }}</td><td>{{ item.name }} / {{ optionLabel(item.size, item.color) }}</td>
              <td>{{ item.stockQuantity }} in stock · {{ item.incomingQuantity }} incoming
                @if (item.suggestedOrderQuantity !== null) { <br />Suggested: {{ item.suggestedOrderQuantity }} }
                <br /><button type="button" (click)="showIncoming(item.id, item.sku)" [disabled]="saving()">View incoming orders and dates</button>
              </td>
              <td><label>Quantity for {{ item.sku }}
                <input #quantity type="number" min="1" max="2147483647" step="1"
                  [value]="item.suggestedOrderQuantity === 0 ? '' : (item.suggestedOrderQuantity ?? 1)"
                  [disabled]="saving()" />
              </label>
              <button type="button" (click)="addLine(item, quantity.valueAsNumber)" [disabled]="saving()">Add</button></td>
            </tr>
          } @empty { <tr><td colspan="4">No matching SKUs.</td></tr> }
        </tbody>
      </table>
      <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="inventoryPage(page.page - 1)" [disabled]="page.page === 0">Previous SKUs</button>
      <button type="button" (click)="inventoryPage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next SKUs</button>
    }
    <h4>Items to order</h4>
    @for (line of draft(); track line.item.id) {
      <p>{{ line.item.sku }} — {{ line.quantity }}
        <label>Unit cost for {{ line.item.sku }}
          <input #unitCost type="text" inputmode="decimal" [value]="line.unitCost"
            (input)="setUnitCost(line.item.id, unitCost.value)" [disabled]="saving()" />
        </label>
        @if (selectedSupplier(); as selected) {
          <app-supplier-cost-suggestion [supplierId]="selected.id" [productId]="line.item.id"
            [sku]="line.item.sku" [currency]="costCurrency()" [hasCosts]="hasCosts(draft())"
            [disabled]="saving() || !!pending()"
            (costSelected)="applySuggestedCost(selected.id, line.item.id, $event)" />
        }
        · Line estimate: {{ estimate([line]) ?? 'Incomplete' }}
        <button type="button" (click)="removeLine(line.item.id)" [disabled]="saving()">Remove</button>
        @if (line.item.preferredSupplier; as preferred) {
          <br />Preferred supplier for {{ line.item.sku }}: {{ preferred.name }}
          @if (preferred.active) {
            <button type="button" (click)="usePreferredSupplier(preferred)" [disabled]="saving() || !!pending()">Use this supplier</button>
          } @else { (archived; unavailable for new orders) }
        }
      </p>
    } @empty { <p>No items selected.</p> }
    <p>Estimated total: {{ estimate(draft()) ?? 'Incomplete' }} {{ costCurrency().toUpperCase() }}</p>
    <button type="button" (click)="create(supplier.value, arrival.value, arrival.validity.valid)" [disabled]="saving() || !!pending() || draft().length === 0">Create purchase order</button>

    @if (incomingSku(); as sku) {
      <h3>Incoming orders for {{ sku }}</h3>
      @if (incomingLoading()) {
        <p>Loading incoming orders...</p>
      } @else if (incomingError()) {
        <p role="alert">Could not load incoming orders. <button type="button" (click)="loadIncoming()">Retry</button></p>
      } @else if (incoming(); as page) {
        <table border="1" cellpadding="6">
          <thead><tr><th>Order</th><th>Supplier</th><th>Remaining</th><th>Expected arrival (UTC)</th><th></th></tr></thead>
          <tbody>
            @for (order of page.items; track order.id) {
              <tr><td>#{{ order.id }}</td><td>{{ order.supplier }}</td><td>{{ order.remainingQuantity }}</td>
                <td>{{ order.expectedArrivalDate ?? 'Not set' }} @if (order.overdue) { <strong>Overdue</strong> }</td>
                <td><button type="button" (click)="open(order.id)" [disabled]="saving() || !!pending()">View</button></td></tr>
            } @empty { <tr><td colspan="5">No incoming orders for this SKU.</td></tr> }
          </tbody>
        </table>
        <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
        <button type="button" (click)="incomingPage(page.page - 1)" [disabled]="page.page === 0">Previous incoming orders</button>
        <button type="button" (click)="incomingPage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next incoming orders</button>
      }
    }

    <h3>Purchase orders</h3>
    <button type="button" (click)="selectListFilter('all')" [attr.aria-pressed]="listFilter() === 'all'">All orders</button>
    <button type="button" (click)="selectListFilter('overdue')" [attr.aria-pressed]="listFilter() === 'overdue'">Overdue queue</button>
    <button type="button" (click)="selectListFilter('follow-up-due')" [attr.aria-pressed]="listFilter() === 'follow-up-due'">Follow-up queue</button>
    @if (listFilter() === 'overdue') { <p>Open overdue orders, oldest expected arrival first (UTC).</p> }
    @if (listFilter() === 'follow-up-due') { <p>Open orders with follow-ups due today or earlier, oldest date first (UTC).</p> }
    @if (listLoading()) {
      <p>Loading purchase orders...</p>
    } @else if (listError()) {
      <p role="alert">Could not load purchase orders. <button type="button" (click)="loadList()">Retry</button></p>
    } @else if (orders(); as page) {
      <table border="1" cellpadding="6">
        <thead><tr><th>Order</th><th>Supplier</th><th>Status</th><th>Expected arrival (UTC)</th><th>Next follow-up (UTC)</th><th>Created (UTC)</th><th></th></tr></thead>
        <tbody>
          @for (order of page.items; track order.id) {
            <tr><td>#{{ order.id }}</td><td>{{ order.supplier }}</td><td>{{ order.status }}</td>
              <td>{{ order.expectedArrivalDate ?? 'Not set' }} @if (order.overdue) { <strong>Overdue</strong> }</td>
              <td>{{ order.nextFollowUpDate ?? 'Not set' }} @if (order.followUpDue) { <strong>Due</strong> }</td>
              <td>{{ order.createdAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td>
              <td><button type="button" (click)="open(order.id)" [disabled]="saving() || !!pending()">View</button></td></tr>
          } @empty { <tr><td colspan="7">{{ listFilter() === 'overdue' ? 'No overdue purchase orders.' : listFilter() === 'follow-up-due' ? 'No follow-ups due.' : 'No purchase orders yet.' }}</td></tr> }
        </tbody>
      </table>
      <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="orderPage(page.page - 1)" [disabled]="page.page === 0">Previous orders</button>
      <button type="button" (click)="orderPage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next orders</button>
      <button type="button" (click)="loadList()">Refresh orders</button>
    }

    @if (detailLoading()) {
      <p>Loading purchase order...</p>
    } @else if (detailError()) {
      <p role="alert">Could not load purchase order. <button type="button" (click)="refreshDetail()">Retry</button></p>
    } @else if (detail(); as order) {
      <h3>Purchase order #{{ order.id }} — {{ order.supplier }}</h3>
      @if (order.supplierId !== null) {
        <p><a routerLink="/admin/suppliers" [queryParams]="{ supplierId: order.supplierId }">View supplier record</a></p>
      }
      <p>Status: {{ order.status }} · Created by {{ order.createdBy }}</p>
      <p>Cost currency: {{ order.costCurrency ?? 'Not set' }} · Estimated total: {{ order.estimatedTotal ?? 'Incomplete' }}</p>
      <p>Expected arrival: {{ order.expectedArrivalDate ?? 'Not set' }} @if (order.overdue) { <strong>Overdue</strong> }</p>
      @if (isOpen(order)) {
        <label>Expected arrival for order #{{ order.id }}
          <input #editArrival type="date" min="1000-01-01" max="9999-12-31"
            [value]="order.expectedArrivalDate ?? ''" [disabled]="saving() || !!pending()" />
        </label>
        <button type="button" (click)="updateArrival(order, editArrival.value, editArrival.validity.valid)" [disabled]="saving() || !!pending()">Save arrival date</button>
        @if (order.expectedArrivalDate) {
          <button type="button" (click)="updateArrival(order, null, true)" [disabled]="saving() || !!pending()">Clear arrival date</button>
        }
      }
      @if (order.cancelledAt) { <p>Cancelled by {{ order.cancelledBy }} at {{ order.cancelledAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.</p> }
      <table border="1" cellpadding="6">
        <thead><tr><th>SKU</th><th>Product / option</th><th>Ordered</th><th>Received</th><th>Unit cost</th><th>Line estimate</th><th>Receive</th></tr></thead>
        <tbody>
          @for (line of order.lines; track line.id) {
            <tr><td>{{ line.sku }}</td><td>{{ line.productName }} / {{ optionLabel(line.size, line.color) }}</td>
              <td>{{ line.orderedQuantity }}</td><td>{{ line.receivedQuantity }}</td>
              <td>{{ line.unitCost ?? 'Not set' }}</td><td>{{ line.estimatedLineTotal ?? 'Incomplete' }}</td><td>
              @if (isOpen(order) && line.receivedQuantity < line.orderedQuantity) {
                <label>Receive {{ line.sku }}
                  <input #receiveQuantity type="number" min="1" [max]="line.orderedQuantity - line.receivedQuantity"
                    step="1" [value]="line.orderedQuantity - line.receivedQuantity" [disabled]="saving() || !!pending()" />
                </label>
                <button type="button" (click)="receive(order, line, receiveQuantity.valueAsNumber)"
                  [disabled]="saving() || !!pending()">Record receipt</button>
              } @else { — }
              </td></tr>
          }
        </tbody>
      </table>
      @if (pending()) {
        <p>Receipt outcome is unknown. Retry the same request safely, or refresh and inspect receipt history before discarding it.</p>
        <button type="button" (click)="retryReceipt()" [disabled]="saving()">Retry same receipt</button>
        <button type="button" (click)="discardPending()" [disabled]="saving()">Discard pending request and refresh</button>
      }
      @if (isOpen(order)) {
        @if (confirmCancel()) {
          <p>Cancel the unreceived quantities? Existing receipts and stock remain unchanged.</p>
          <button type="button" (click)="cancel(order.id)" [disabled]="saving() || !!pending()">Confirm cancellation</button>
          <button type="button" (click)="confirmCancel.set(false)">Keep order open</button>
        } @else {
          <button type="button" (click)="confirmCancel.set(true)" [disabled]="saving() || !!pending()">Cancel purchase order</button>
        }
      }
      <button type="button" (click)="refreshDetail()" [disabled]="saving()">Refresh order</button>
      <app-purchase-order-invoices [order]="order" />
      <h4>Receipt history</h4>
      <p>Reversing a receipt removes its entire quantity from available stock. It cannot be undone.</p>
      @if (receiptHistory(); as history) {
        <table border="1" cellpadding="6">
          <thead><tr><th>Time (UTC)</th><th>SKU</th><th>Quantity</th><th>Received by</th><th>Reversal</th></tr></thead>
          <tbody>
            @for (receipt of history.items; track receipt.id) {
              <tr><td>{{ receipt.receivedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td><td>{{ receipt.sku }}</td>
                <td>{{ receipt.quantity }}</td><td>{{ receipt.receivedBy }}</td>
                <td>
                  @if (receipt.reversedAt) {
                    Reversed by {{ receipt.reversedBy }} at {{ receipt.reversedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC:
                    {{ receipt.reversalReason }}
                  } @else if (reversalTarget() === receipt.id) {
                    <label>Reason for reversing receipt #{{ receipt.id }}
                      <input #reverseReason maxlength="500" required [value]="reversalReason()"
                        (input)="reversalReason.set(reverseReason.value)" [disabled]="saving() || reversalUnconfirmed()" />
                    </label>
                    <button type="button" (click)="reverseReceipt(order.id, receipt.id)"
                      [disabled]="saving() || !!pending()">Confirm full reversal</button>
                    <button type="button" (click)="cancelReversal()" [disabled]="saving()">
                      {{ reversalUnconfirmed() ? 'Inspect history' : 'Keep receipt' }}
                    </button>
                    @if (reversalUnconfirmed()) {
                      <p>Outcome unconfirmed. Retry the same reason or inspect receipt history before another correction.</p>
                    }
                  } @else {
                    <button type="button" (click)="startReversal(receipt.id)"
                      [disabled]="saving() || !!pending() || reversalUnconfirmed()">Reverse receipt #{{ receipt.id }}</button>
                  }
                </td></tr>
            } @empty { <tr><td colspan="5">No receipts recorded.</td></tr> }
          </tbody>
        </table>
        <p>Page {{ history.totalPages ? history.page + 1 : 0 }} of {{ history.totalPages }}</p>
        <button type="button" (click)="receiptPage(history.page - 1)" [disabled]="history.page === 0 || saving() || reversalUnconfirmed()">Previous receipts</button>
        <button type="button" (click)="receiptPage(history.page + 1)" [disabled]="history.page + 1 >= history.totalPages || saving() || reversalUnconfirmed()">Next receipts</button>
      }
      <h4>Supplier follow-up history</h4>
      <p>Internal notes only; recording a follow-up does not contact the supplier.</p>
      <p>Next follow-up (UTC): {{ order.nextFollowUpDate ?? 'Not set' }} @if (order.followUpDue) { <strong>Due</strong> }</p>
      @if (isOpen(order)) {
        <label>Next follow-up date for order #{{ order.id }}
          <input #followUpDate type="date" min="1000-01-01" max="9999-12-31"
            [value]="order.nextFollowUpDate ?? ''" [disabled]="saving() || !!pending()" />
        </label>
        <button type="button" (click)="updateFollowUpReminder(order, followUpDate.value, followUpDate.validity.valid)"
          [disabled]="saving() || !!pending()">Save follow-up date</button>
        @if (order.nextFollowUpDate) {
          <button type="button" (click)="updateFollowUpReminder(order, null, true)" [disabled]="saving() || !!pending()">Clear follow-up date</button>
        }
        <p>Recording a note does not change the follow-up date; clear or reschedule it separately.</p>
      }
      <form (submit)="$event.preventDefault(); addFollowUp(order)">
        <label>Follow-up note for order #{{ order.id }}
          <textarea #followUpText maxlength="2000" required [value]="followUpDraft()"
            (input)="followUpDraft.set(followUpText.value)" [disabled]="saving() || !!pending()"></textarea>
        </label>
        <button type="submit" [disabled]="saving() || !!pending()">Record follow-up</button>
      </form>
      @if (followUpLoading()) {
        <p>Loading follow-ups...</p>
      } @else if (followUpError()) {
        <p role="alert">Could not load follow-ups. <button type="button" (click)="loadFollowUps()">Retry</button></p>
      } @else if (followUpHistory(); as history) {
        <table border="1" cellpadding="6">
          <thead><tr><th>Recorded (UTC)</th><th>Recorded by</th><th>Note</th></tr></thead>
          <tbody>
            @for (followUp of history.items; track followUp.id) {
              <tr><td>{{ followUp.recordedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }}</td>
                <td>{{ followUp.recordedBy }}</td><td style="white-space: pre-wrap">{{ followUp.note }}</td></tr>
            } @empty { <tr><td colspan="3">No follow-ups recorded.</td></tr> }
          </tbody>
        </table>
        <p>Page {{ history.totalPages ? history.page + 1 : 0 }} of {{ history.totalPages }}</p>
        <button type="button" (click)="followUpPage(history.page - 1)" [disabled]="history.page === 0 || saving()">Previous follow-ups</button>
        <button type="button" (click)="followUpPage(history.page + 1)" [disabled]="history.page + 1 >= history.totalPages || saving()">Next follow-ups</button>
        <button type="button" (click)="loadFollowUps()" [disabled]="saving()">Refresh follow-ups</button>
      }
    }
  `,
})
export class AdminPurchaseOrdersComponent implements OnInit, OnDestroy {
  private readonly products = inject(ProductService);
  private readonly purchaseOrders = inject(PurchaseOrderService);
  private readonly route = inject(ActivatedRoute);
  private requests = new Subscription();
  private inventoryRequest?: Subscription;
  private detailRequest?: Subscription;
  private listRequest?: Subscription;
  private incomingRequest?: Subscription;
  private followUpRequest?: Subscription;
  private selectedId: number | null = null;
  private skuPage = 0;
  private listPage = 0;
  private historyPage = 0;
  private followUpPageNumber = 0;
  private incomingProductId: number | null = null;
  private incomingPageNumber = 0;
  readonly query = signal('');
  readonly draft = signal<DraftLine[]>([]);
  readonly costCurrency = signal('');
  readonly estimate = estimate;
  readonly hasCosts = hasCosts;
  readonly selectedSupplier = signal<Pick<Supplier, 'id' | 'name'> | null>(null);
  readonly inventory = signal<InventoryPage | null>(null);
  readonly orders = signal<PurchasePage<PurchaseOrderSummary> | null>(null);
  readonly listFilter = signal<PurchaseOrderListFilter>('all');
  readonly detail = signal<PurchaseOrder | null>(null);
  readonly receiptHistory = signal<PurchasePage<PurchaseReceipt> | null>(null);
  readonly followUpHistory = signal<PurchasePage<PurchaseOrderFollowUp> | null>(null);
  readonly followUpDraft = signal('');
  readonly followUpLoading = signal(false);
  readonly followUpError = signal(false);
  readonly incoming = signal<PurchasePage<IncomingPurchaseOrder> | null>(null);
  readonly incomingSku = signal<string | null>(null);
  readonly incomingLoading = signal(false);
  readonly incomingError = signal(false);
  readonly inventoryLoading = signal(false);
  readonly inventoryError = signal(false);
  readonly listLoading = signal(false);
  readonly listError = signal(false);
  readonly detailLoading = signal(false);
  readonly detailError = signal(false);
  readonly saving = signal(false);
  readonly confirmCancel = signal(false);
  readonly pending = signal<{ orderId: number; request: PurchaseReceiptRequest } | null>(null);
  readonly reversalTarget = signal<number | null>(null);
  readonly reversalReason = signal('');
  readonly reversalUnconfirmed = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    const sku = this.route.snapshot.queryParamMap.get('sku');
    const orderId = this.route.snapshot.queryParamMap.get('orderId');
    const incomingId = this.route.snapshot.queryParamMap.get('incomingProductId');
    if (sku && sku.length <= 100) this.query.set(sku);
    if (incomingId && /^[1-9]\d*$/.test(incomingId) && Number.isSafeInteger(Number(incomingId))) {
      this.showIncoming(Number(incomingId), sku && sku.length <= 100 ? sku : `SKU #${incomingId}`);
    } else if (incomingId) {
      this.error.set('Invalid incoming SKU ID.');
    }
    this.loadInventory();
    this.loadList();
    if (orderId && /^[1-9]\d*$/.test(orderId) && Number.isSafeInteger(Number(orderId))) {
      this.open(Number(orderId));
    } else if (orderId) {
      this.error.set('Invalid purchase order ID.');
    }
  }

  ngOnDestroy(): void {
    this.requests.unsubscribe();
    this.inventoryRequest?.unsubscribe();
    this.listRequest?.unsubscribe();
    this.detailRequest?.unsubscribe();
    this.incomingRequest?.unsubscribe();
    this.followUpRequest?.unsubscribe();
  }

  searchSkus(query: string): void {
    this.query.set(query.trim());
    this.skuPage = 0;
    this.loadInventory();
  }

  inventoryPage(page: number): void { this.skuPage = page; this.loadInventory(); }
  orderPage(page: number): void { this.listPage = page; this.loadList(); }
  selectListFilter(filter: PurchaseOrderListFilter): void {
    this.listFilter.set(filter);
    this.listPage = 0;
    this.loadList();
  }
  receiptPage(page: number): void { this.historyPage = page; this.refreshDetail(); }
  followUpPage(page: number): void { this.followUpPageNumber = page; this.loadFollowUps(); }
  incomingPage(page: number): void { this.incomingPageNumber = page; this.loadIncoming(); }

  showIncoming(productId: number, sku: string): void {
    this.incomingProductId = productId;
    this.incomingSku.set(sku);
    this.incomingPageNumber = 0;
    this.loadIncoming();
  }

  loadIncoming(): void {
    if (this.incomingProductId === null) return;
    this.incomingRequest?.unsubscribe();
    this.incomingLoading.set(true);
    this.incomingError.set(false);
    this.incomingRequest = this.purchaseOrders.incoming(this.incomingProductId, this.incomingPageNumber).subscribe({
      next: page => {
        if (page.items.length === 0 && page.page > 0) {
          this.incomingPageNumber = Math.max(0, page.totalPages - 1);
          this.loadIncoming();
          return;
        }
        this.incoming.set(page);
        this.incomingLoading.set(false);
      },
      error: () => { this.incomingError.set(true); this.incomingLoading.set(false); },
    });
  }

  loadInventory(): void {
    this.inventoryRequest?.unsubscribe();
    this.inventoryLoading.set(true);
    this.inventoryError.set(false);
    this.inventoryRequest = this.products.getInventory('all', 5, this.query(), this.skuPage).subscribe({
      next: page => { this.inventory.set(page); this.inventoryLoading.set(false); },
      error: () => { this.inventoryError.set(true); this.inventoryLoading.set(false); },
    });
  }

  loadList(): void {
    this.listRequest?.unsubscribe();
    this.listLoading.set(true);
    this.listError.set(false);
    this.listRequest = this.purchaseOrders.list(this.listPage, this.listFilter()).subscribe({
      next: page => {
        if (page.items.length === 0 && page.page > 0) {
          this.listPage = Math.max(0, page.totalPages - 1);
          this.loadList();
          return;
        }
        this.orders.set(page);
        this.listLoading.set(false);
      },
      error: () => { this.listError.set(true); this.listLoading.set(false); },
    });
  }

  open(id: number): void {
    if (this.pending() || this.saving() || this.reversalUnconfirmed()) return;
    this.selectedId = id;
    this.reversalTarget.set(null);
    this.reversalReason.set('');
    this.historyPage = 0;
    this.followUpPageNumber = 0;
    this.followUpDraft.set('');
    this.confirmCancel.set(false);
    this.refreshDetail();
    this.loadFollowUps();
  }

  loadFollowUps(): void {
    if (this.selectedId === null) return;
    this.followUpRequest?.unsubscribe();
    this.followUpLoading.set(true);
    this.followUpError.set(false);
    this.followUpRequest = this.purchaseOrders.followUps(this.selectedId, this.followUpPageNumber).subscribe({
      next: page => {
        if (page.items.length === 0 && page.page > 0) {
          this.followUpPageNumber = Math.max(0, page.totalPages - 1);
          this.loadFollowUps();
          return;
        }
        this.followUpHistory.set(page);
        this.followUpLoading.set(false);
      },
      error: () => { this.followUpError.set(true); this.followUpLoading.set(false); },
    });
  }

  addFollowUp(order: PurchaseOrder): void {
    if (this.saving() || this.pending() || this.selectedId !== order.id) return;
    const raw = this.followUpDraft();
    const note = raw.trim();
    if (!note || raw.length > 2000) {
      this.error.set('Enter a follow-up note of up to 2000 characters.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.purchaseOrders.addFollowUp(order.id, note).subscribe({
      next: () => {
        this.saving.set(false);
        this.followUpDraft.set('');
        this.message.set('Follow-up recorded.');
        this.followUpPageNumber = 0;
        this.loadFollowUps();
      },
      error: () => {
        this.saving.set(false);
        this.error.set('Could not confirm the follow-up was saved. Refresh history before trying again.');
      },
    }));
  }

  refreshDetail(): void {
    if (this.selectedId === null) return;
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(true);
    this.detailError.set(false);
    this.detailRequest = forkJoin({
      order: this.purchaseOrders.get(this.selectedId),
      receipts: this.purchaseOrders.receipts(this.selectedId, this.historyPage),
    }).subscribe({
      next: result => {
        this.detail.set(result.order);
        this.receiptHistory.set(result.receipts);
        this.detailLoading.set(false);
        const reversal = result.receipts.items.find(receipt => receipt.id === this.reversalTarget());
        if (this.reversalUnconfirmed() && reversal?.reversedAt) {
          const sameReason = reversal.reversalReason === this.reversalReason().trim();
          this.reversalTarget.set(null);
          this.reversalReason.set('');
          this.reversalUnconfirmed.set(false);
          this.error.set(null);
          this.message.set(sameReason ? 'Receipt reversal confirmed in history.'
            : 'Receipt was reversed with a different reason. Review its history.');
          this.loadList();
          this.loadInventory();
          this.loadIncoming();
        }
      },
      error: () => { this.detailError.set(true); this.detailLoading.set(false); },
    });
  }

  addLine(item: InventoryItem, quantity: number): void {
    this.message.set(null);
    if (!this.validQuantity(quantity)) {
      this.error.set('Enter a positive whole quantity up to 2147483647.');
    } else if (this.draft().some(line => line.item.id === item.id)) {
      this.error.set('That SKU is already selected. Remove it before changing its quantity.');
    } else if (this.draft().length >= 50) {
      this.error.set('A purchase order can contain at most 50 SKUs.');
    } else {
      this.error.set(null);
      this.draft.update(lines => [...lines, { item, quantity, unitCost: '' }]);
    }
  }

  removeLine(id: number): void { this.draft.update(lines => lines.filter(line => line.item.id !== id)); }
  setUnitCost(id: number, unitCost: string): void {
    this.draft.update(lines => lines.map(line => line.item.id === id ? { ...line, unitCost } : line));
  }

  applySuggestedCost(supplierId: number, productId: number, cost: PurchaseCostSuggestion): void {
    if (this.saving() || this.pending() || this.selectedSupplier()?.id !== supplierId
      || !this.draft().some(line => line.item.id === productId)
      || suggestionConflicts(this.costCurrency(), hasCosts(this.draft()), cost.currency)) return;
    if (!costValue(this.costCurrency())) this.costCurrency.set(cost.currency);
    this.setUnitCost(productId, cost.unitCost);
  }

  usePreferredSupplier(supplier: PreferredSupplier): void {
    if (!this.saving() && !this.pending() && supplier.active) this.selectedSupplier.set(supplier);
  }

  create(supplier: string, arrival: string, arrivalValid: boolean): void {
    if (this.saving() || this.pending()) return;
    const selected = this.selectedSupplier();
    const name = supplier.trim();
    if ((!selected && (!name || name.length > 200)) || this.draft().length === 0) {
      this.error.set('Enter a supplier and select at least one SKU.');
      return;
    }
    if (!arrivalValid || !this.validDate(arrival)) {
      this.error.set('Enter an arrival date between years 1000 and 9999.');
      return;
    }
    if (!validCosts(this.costCurrency(), this.draft())) {
      this.error.set('Enter a three-letter currency and nonnegative unit costs with at most 10 whole digits and two decimal places.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    const lines = this.draft().map(line => ({
      productId: line.item.id, quantity: line.quantity, unitCost: costValue(line.unitCost),
    }));
    const currency = costValue(this.costCurrency())?.toUpperCase() ?? null;
    const request = selected
      ? this.purchaseOrders.create(null, lines, arrival || null, selected.id, currency)
      : this.purchaseOrders.create(name, lines, arrival || null, undefined, currency);
    this.requests.add(request.subscribe({
      next: order => {
        this.saving.set(false);
        this.draft.set([]);
        this.costCurrency.set('');
        this.selectedSupplier.set(null);
        this.message.set(`Purchase order #${order.id} created. It has not been sent to the supplier.`);
        this.listPage = 0;
        this.loadList();
        this.loadInventory();
        this.loadIncoming();
        this.open(order.id);
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 400
          ? 'The order was rejected. Check the currency and unit costs.'
          : error.status === 409
          ? 'The supplier is archived. Choose another supplier before trying again.'
          : 'Could not confirm creation. Refresh the order list before trying again.');
      },
    }));
  }

  updateArrival(order: PurchaseOrder, arrival: string | null, arrivalValid: boolean): void {
    if (this.saving() || this.pending()) return;
    if (!arrivalValid || arrival === '' || (arrival !== null && !this.validDate(arrival))) {
      this.error.set('Enter an arrival date between years 1000 and 9999.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.purchaseOrders.updateArrival(order.id, order.expectedArrivalDate, arrival).subscribe({
      next: updated => {
        this.saving.set(false);
        this.detail.set(updated);
        this.message.set('Expected arrival updated.');
        this.loadList();
        this.loadIncoming();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'The order or arrival date changed. Refresh the order before updating it.'
          : 'Could not update the expected arrival.');
      },
    }));
  }

  updateFollowUpReminder(order: PurchaseOrder, date: string | null, valid: boolean): void {
    if (this.saving() || this.pending() || this.selectedId !== order.id) return;
    if (!valid || date === '' || (date !== null && !this.validDate(date))) {
      this.error.set('Enter a follow-up date between years 1000 and 9999.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.purchaseOrders.updateFollowUpReminder(order.id, order.nextFollowUpDate, date).subscribe({
      next: updated => {
        this.saving.set(false);
        this.detail.set(updated);
        this.message.set('Follow-up date updated.');
        this.loadList();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'The order or follow-up date changed. Refresh the order before updating it.'
          : 'Could not confirm the follow-up date update. Refresh the order before trying again.');
      },
    }));
  }

  receive(order: PurchaseOrder, line: PurchaseOrderLine, quantity: number): void {
    if (this.saving() || this.pending()) return;
    if (!this.validQuantity(quantity) || quantity > line.orderedQuantity - line.receivedQuantity) {
      this.error.set('Enter a whole quantity within the remaining amount.');
      return;
    }
    if (!globalThis.crypto?.randomUUID) {
      this.error.set('A secure browser context is required to record receipts.');
      return;
    }
    this.pending.set({ orderId: order.id, request: {
      lineId: line.id, quantity, expectedReceived: line.receivedQuantity, requestKey: crypto.randomUUID(),
    } });
    this.retryReceipt();
  }

  retryReceipt(): void {
    const pending = this.pending();
    if (!pending || this.saving()) return;
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.purchaseOrders.receive(pending.orderId, pending.request).subscribe({
      next: receipt => {
        this.saving.set(false);
        this.pending.set(null);
        this.message.set(receipt.reversedAt
          ? 'This receipt was already recorded and subsequently reversed. Review its history.'
          : 'Receipt recorded.');
        this.historyPage = 0;
        this.refreshDetail();
        this.loadList();
        this.loadInventory();
        this.loadIncoming();
      },
      error: error => {
        this.saving.set(false);
        if (error.status === 400 || error.status === 404 || error.status === 409) {
          this.pending.set(null);
          this.error.set('Receipt was rejected. Refresh the order and check the remaining quantity and SKU.');
          this.refreshDetail();
        } else {
          this.error.set('Could not confirm the receipt. Retry the same request or inspect history before discarding it.');
        }
      },
    }));
  }

  discardPending(): void {
    this.pending.set(null);
    this.error.set(null);
    this.historyPage = 0;
    this.refreshDetail();
  }

  startReversal(receiptId: number): void {
    if (this.saving() || this.pending() || this.reversalUnconfirmed()) return;
    this.reversalTarget.set(receiptId);
    this.reversalReason.set('');
  }

  cancelReversal(): void {
    if (this.saving()) return;
    this.reversalTarget.set(null);
    this.reversalReason.set('');
    this.reversalUnconfirmed.set(false);
    this.refreshDetail();
    this.loadList();
    this.loadInventory();
    this.loadIncoming();
  }

  reverseReceipt(orderId: number, receiptId: number): void {
    if (this.saving() || this.pending() || this.selectedId !== orderId || this.reversalTarget() !== receiptId) return;
    const reason = this.reversalReason().trim();
    if (!reason || this.reversalReason().length > 500) {
      this.error.set('Enter a reversal reason of up to 500 characters.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.purchaseOrders.reverseReceipt(orderId, receiptId, reason).subscribe({
      next: () => {
        this.saving.set(false);
        this.reversalTarget.set(null);
        this.reversalReason.set('');
        this.reversalUnconfirmed.set(false);
        this.message.set('Receipt reversed.');
        this.refreshDetail();
        this.loadList();
        this.loadInventory();
        this.loadIncoming();
      },
      error: error => {
        this.saving.set(false);
        if (error.status === 400 || error.status === 404 || error.status === 409) {
          this.reversalUnconfirmed.set(false);
          this.error.set('Reversal was rejected. Check receipt history, available stock and SKU details before trying again.');
          this.refreshDetail();
        } else {
          this.reversalUnconfirmed.set(true);
          this.error.set('Could not confirm the reversal. Retry the same reason or inspect receipt history.');
        }
      },
    }));
  }

  cancel(id: number): void {
    if (this.saving() || this.pending()) return;
    this.saving.set(true);
    this.error.set(null);
    this.requests.add(this.purchaseOrders.cancel(id).subscribe({
      next: () => {
        this.saving.set(false);
        this.confirmCancel.set(false);
        this.message.set('Purchase order cancelled; previous receipts remain recorded.');
        this.refreshDetail();
        this.loadList();
        this.loadInventory();
        this.loadIncoming();
      },
      error: () => {
        this.saving.set(false);
        this.error.set('Could not cancel the purchase order. Refresh and check its status.');
      },
    }));
  }

  isOpen(order: PurchaseOrder): boolean { return order.status === 'OPEN' || order.status === 'PARTIALLY_RECEIVED'; }
  optionLabel(size: string | null, color: string | null): string { return [size, color].filter(Boolean).join(' / ') || 'Default'; }
  private validQuantity(quantity: number): boolean {
    return Number.isInteger(quantity) && quantity > 0 && quantity <= 2147483647;
  }
  private validDate(value: string): boolean {
    return value === '' || /^[1-9]\d{3}-\d{2}-\d{2}$/.test(value);
  }
}
