import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { IncomingPurchaseOrder, PurchaseCostSuggestion, PurchaseInvoice, PurchaseInvoiceDiscrepancy, PurchaseInvoiceDiscrepancyFilter, PurchaseInvoiceReconciliationLine, PurchaseInvoiceRequest, PurchaseOrder, PurchaseOrderFollowUp, PurchaseOrderListFilter, PurchaseOrderSummary, PurchasePage, PurchaseReceipt, PurchaseReceiptRequest } from '../models/purchase-order.model';

@Injectable({ providedIn: 'root' })
export class PurchaseOrderService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/purchase-orders`;

  list(page: number, status: PurchaseOrderListFilter) {
    return this.http.get<PurchasePage<PurchaseOrderSummary>>(this.url, {
      params: new HttpParams().set('page', page).set('size', 20).set('status', status),
    });
  }

  get(id: number) {
    return this.http.get<PurchaseOrder>(`${this.url}/${id}`);
  }

  costSuggestion(supplierId: number, productId: number) {
    return this.http.get<{ suggestion: PurchaseCostSuggestion | null }>(`${this.url}/cost-suggestion`, {
      params: new HttpParams().set('supplierId', supplierId).set('productId', productId),
    });
  }

  costHistory(supplierId: number, productId: number, page: number) {
    return this.http.get<PurchasePage<PurchaseCostSuggestion>>(`${this.url}/cost-history`, {
      params: new HttpParams().set('supplierId', supplierId).set('productId', productId)
        .set('page', page).set('size', 10),
    });
  }

  create(supplier: string | null, lines: { productId: number; quantity: number; unitCost?: string | null }[],
      expectedArrivalDate: string | null, supplierId?: number, costCurrency?: string | null) {
    return this.http.post<PurchaseOrder>(this.url, {
      supplier, lines, expectedArrivalDate, ...(supplierId === undefined ? {} : { supplierId }),
      ...(costCurrency === undefined ? {} : { costCurrency }),
    });
  }

  updateArrival(id: number, expectedDate: string | null, expectedArrivalDate: string | null) {
    return this.http.put<PurchaseOrder>(`${this.url}/${id}/expected-arrival`, {
      expectedDate, enabled: expectedArrivalDate !== null, expectedArrivalDate,
    });
  }

  updateFollowUpReminder(id: number, expectedDate: string | null, nextFollowUpDate: string | null) {
    return this.http.put<PurchaseOrder>(`${this.url}/${id}/follow-up-reminder`, {
      expectedDate, enabled: nextFollowUpDate !== null, nextFollowUpDate,
    });
  }

  incoming(productId: number, page: number) {
    return this.http.get<PurchasePage<IncomingPurchaseOrder>>(`${this.url}/incoming`, {
      params: new HttpParams().set('productId', productId).set('page', page).set('size', 20),
    });
  }

  cancel(id: number) {
    return this.http.post<PurchaseOrder>(`${this.url}/${id}/cancel`, {});
  }

  receipts(id: number, page: number) {
    return this.http.get<PurchasePage<PurchaseReceipt>>(`${this.url}/${id}/receipts`, {
      params: new HttpParams().set('page', page).set('size', 20),
    });
  }

  receive(id: number, request: PurchaseReceiptRequest) {
    return this.http.post<PurchaseReceipt>(`${this.url}/${id}/receipts`, request);
  }

  reverseReceipt(id: number, receiptId: number, reason: string) {
    return this.http.post<PurchaseReceipt>(`${this.url}/${id}/receipts/${receiptId}/reverse`, { reason });
  }

  invoices(id: number, page: number) {
    return this.http.get<PurchasePage<PurchaseInvoice>>(`${this.url}/${id}/invoices`, {
      params: new HttpParams().set('page', page).set('size', 20),
    });
  }

  invoiceReconciliation(id: number) {
    return this.http.get<PurchaseInvoiceReconciliationLine[]>(`${this.url}/${id}/invoice-reconciliation`);
  }

  invoiceDiscrepancies(page: number, type: PurchaseInvoiceDiscrepancyFilter) {
    return this.http.get<PurchasePage<PurchaseInvoiceDiscrepancy>>(`${this.url}/invoice-discrepancies`, {
      params: new HttpParams().set('page', page).set('size', 20).set('type', type),
    });
  }

  recordInvoice(id: number, request: PurchaseInvoiceRequest) {
    return this.http.post<PurchaseInvoice>(`${this.url}/${id}/invoices`, request);
  }

  voidInvoice(id: number, invoiceId: number, reason: string) {
    return this.http.post<PurchaseInvoice>(`${this.url}/${id}/invoices/${invoiceId}/void`, { reason });
  }

  followUps(id: number, page: number) {
    return this.http.get<PurchasePage<PurchaseOrderFollowUp>>(`${this.url}/${id}/follow-ups`, {
      params: new HttpParams().set('page', page).set('size', 20),
    });
  }

  addFollowUp(id: number, note: string) {
    return this.http.post<PurchaseOrderFollowUp>(`${this.url}/${id}/follow-ups`, { note });
  }
}
