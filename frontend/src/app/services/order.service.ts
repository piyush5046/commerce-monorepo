import { HttpClient, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { CreateOrderRequest, OrderResponse } from '../models/order.model';

@Injectable({ providedIn: 'root' })
export class OrderService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/orders`;

  createOrder(payload: CreateOrderRequest, idempotencyKey: string): Observable<OrderResponse> {
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<OrderResponse>(this.apiUrl, payload, { headers });
  }

  getOrders(): Observable<OrderResponse[]> {
    return this.http.get<OrderResponse[]>(this.apiUrl);
  }

  cancelOrder(id: number): Observable<OrderResponse> {
    return this.http.post<OrderResponse>(`${this.apiUrl}/${id}/cancel`, {});
  }

  updateOrderStatus(
    id: number,
    status: OrderStatus,
    carrier?: string,
    trackingNumber?: string,
  ): Observable<OrderResponse> {
    return this.http.patch<OrderResponse>(`${this.apiUrl}/${id}/status`, {
      status,
      carrier,
      trackingNumber,
    });
  }
}

export type OrderStatus = 'PENDING' | 'CONFIRMED' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';