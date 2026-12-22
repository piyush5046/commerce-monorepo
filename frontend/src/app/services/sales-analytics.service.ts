import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { OrderStatus } from './order.service';

export interface SalesDashboard {
  from: string;
  to: string;
  orderCount: number;
  orderStatuses: Record<OrderStatus, number>;
  groups: SalesCurrencyGroup[];
}

export interface SalesCurrencyGroup {
  currency: string | null;
  orderCount: number;
  paidOrders: number;
  grossPaid: number | null;
  refundedOrders: number;
  refundedAmount: number | null;
  netPaid: number | null;
  pendingRefundOrders: number;
  failedRefundOrders: number;
  topProducts: { sku: string; name: string; units: number; merchandiseAmount: number | null }[];
}

@Injectable({ providedIn: 'root' })
export class SalesAnalyticsService {
  private readonly http = inject(HttpClient);

  dashboard(from: string, to: string): Observable<SalesDashboard> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<SalesDashboard>(`${environment.apiBaseUrl}/admin/sales/currencies`, { params });
  }
}
