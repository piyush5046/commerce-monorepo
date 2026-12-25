import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { PurchaseOrder } from '../models/purchase-order.model';
import { ReplenishmentDraft, ReplenishmentDraftLineInput, ReplenishmentDraftPage } from '../models/replenishment-draft.model';

@Injectable({ providedIn: 'root' })
export class ReplenishmentDraftService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/inventory/replenishment-drafts`;

  list(page: number) {
    return this.http.get<ReplenishmentDraftPage>(this.url, {
      params: new HttpParams().set('page', page).set('size', 20),
    });
  }

  get(id: number) { return this.http.get<ReplenishmentDraft>(`${this.url}/${id}`); }

  create(supplierId: number, lines: ReplenishmentDraftLineInput[], costCurrency?: string | null) {
    return this.http.post<ReplenishmentDraft>(this.url, { supplierId, lines, ...(costCurrency === undefined ? {} : { costCurrency }) });
  }

  update(id: number, expectedRevision: number, lines: ReplenishmentDraftLineInput[], costCurrency?: string | null) {
    return this.http.put<ReplenishmentDraft>(`${this.url}/${id}`, {
      expectedRevision, lines, ...(costCurrency === undefined ? {} : { updateCosts: true, costCurrency }),
    });
  }

  delete(id: number, expectedRevision: number) {
    return this.http.delete<void>(`${this.url}/${id}`, {
      params: new HttpParams().set('expectedRevision', expectedRevision),
    });
  }

  convert(id: number, expectedRevision: number) {
    return this.http.post<PurchaseOrder>(`${this.url}/${id}/convert`, { expectedRevision });
  }
}
