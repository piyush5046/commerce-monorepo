import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { Supplier, SupplierInput, SupplierPage } from '../models/supplier.model';

@Injectable({ providedIn: 'root' })
export class SupplierService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/suppliers`;

  list(query: string, page: number, status: 'active' | 'all') {
    return this.http.get<SupplierPage>(this.url, {
      params: new HttpParams().set('q', query).set('page', page).set('size', 20).set('status', status),
    });
  }

  get(id: number) {
    return this.http.get<Supplier>(`${this.url}/${id}`);
  }

  create(input: SupplierInput) {
    return this.http.post<Supplier>(this.url, input);
  }

  update(id: number, expectedRevision: number, input: SupplierInput) {
    return this.http.put<Supplier>(`${this.url}/${id}`, { ...input, expectedRevision });
  }

  setActive(id: number, expectedRevision: number, active: boolean) {
    return this.http.put<Supplier>(`${this.url}/${id}/status`, { expectedRevision, active });
  }
}
