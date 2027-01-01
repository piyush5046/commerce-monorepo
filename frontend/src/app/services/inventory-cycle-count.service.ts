import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { CreateCycleCount, CycleCount, CycleCountPage } from '../models/inventory-cycle-count.model';

@Injectable({ providedIn: 'root' })
export class InventoryCycleCountService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/inventory/cycle-counts`;

  list(page: number) {
    return this.http.get<CycleCountPage>(this.url, { params: new HttpParams().set('page', page).set('size', 20) });
  }
  get(id: number) { return this.http.get<CycleCount>(`${this.url}/${id}`); }
  create(request: CreateCycleCount) { return this.http.post<CycleCount>(this.url, request); }
  start(id: number, lineId: number, expectedRevision: number) {
    return this.http.post<CycleCount>(`${this.url}/${id}/lines/${lineId}/start`, { expectedRevision });
  }
  count(id: number, lineId: number, expectedRevision: number, countedStock: number) {
    return this.http.post<CycleCount>(`${this.url}/${id}/lines/${lineId}/count`, { expectedRevision, countedStock });
  }
  apply(id: number, lineId: number, expectedRevision: number, reason: string) {
    return this.http.post<CycleCount>(`${this.url}/${id}/lines/${lineId}/apply`, { expectedRevision, reason });
  }
  close(id: number) { return this.http.post<CycleCount>(`${this.url}/${id}/close`, { confirmed: true }); }
}
