import { HttpClient, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import {
  CreateOrderRequest,
  OrderResponse,
  OrderSearchFilters,
  OrderSearchPage,
  OrderTimeline,
  ReturnRequestResponse,
  ReturnStatus,
  ShipmentTrackingTimeline,
} from '../models/order.model';
import { AdminReturnQueuePage } from '../models/admin-return-queue.model';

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

  searchOrders(filters: OrderSearchFilters, page: number): Observable<OrderSearchPage> {
    return this.http.get<OrderSearchPage>(`${this.apiUrl}/search`, {
      params: { ...filters, page, size: 20 },
    });
  }

  exportOrders(filters: OrderSearchFilters): Observable<Blob> {
    return this.http.get(`${environment.apiBaseUrl}/admin/orders/export`, {
      params: { ...filters }, responseType: 'blob',
    });
  }

  getOrder(id: number): Observable<OrderResponse> {
    return this.http.get<OrderResponse>(`${this.apiUrl}/${id}`);
  }

  getActivity(id: number, page: number): Observable<OrderTimeline> {
    return this.http.get<OrderTimeline>(`${this.apiUrl}/${id}/activity`, {
      params: { page, size: 50 },
    });
  }

  getShipmentEvents(id: number, page: number): Observable<ShipmentTrackingTimeline> {
    return this.http.get<ShipmentTrackingTimeline>(`${this.apiUrl}/${id}/shipment-events`, {
      params: { page, size: 50 },
    });
  }

  reconcileCurrency(id: number, currency: string, evidence: string): Observable<{ orderId: number; currency: string }> {
    return this.http.put<{ orderId: number; currency: string }>(
      `${environment.apiBaseUrl}/admin/orders/${id}/currency`, { currency, evidence, confirmed: true },
    );
  }

  cancelOrder(id: number): Observable<OrderResponse> {
    return this.http.post<OrderResponse>(`${this.apiUrl}/${id}/cancel`, {});
  }

  requestReturn(
    orderId: number,
    reason: string,
    items: { orderItemId: number; quantity: number }[],
    exchangeProductId?: number,
  ): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(`${this.apiUrl}/${orderId}/returns`, {
      reason, items, ...(exchangeProductId === undefined ? {} : { exchangeProductId }),
    });
  }

  requestGuestReturn(
    token: string,
    reason: string,
    items: { orderItemId: number; quantity: number }[],
  ): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(`${environment.apiBaseUrl}/guest-orders/returns`, {
      reason, items,
    }, { headers: new HttpHeaders({ 'X-Guest-Order-Token': token }) });
  }

  submitGuestReturnTracking(
    token: string,
    returnId: number,
    carrier: string,
    trackingNumber: string,
  ): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${environment.apiBaseUrl}/guest-orders/returns/${returnId}/tracking`,
      { carrier, trackingNumber },
      { headers: new HttpHeaders({ 'X-Guest-Order-Token': token }) },
    );
  }

  reviewReturn(
    orderId: number,
    returnId: number,
    decision: 'APPROVE' | 'REJECT',
    adminNote: string,
  ): Observable<ReturnRequestResponse> {
    return this.http.patch<ReturnRequestResponse>(`${this.apiUrl}/${orderId}/returns/${returnId}`, {
      decision,
      adminNote,
    });
  }

  receiveAndInspectReturn(orderId: number, returnId: number): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/receive`, {},
    );
  }

  updateReturnTracking(
    orderId: number,
    returnId: number,
    carrier: string,
    trackingNumber: string,
  ): Observable<ReturnRequestResponse> {
    return this.http.patch<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/tracking`, {
      carrier,
      trackingNumber,
      },
    );
  }

  submitReturnTracking(
    orderId: number,
    returnId: number,
    carrier: string,
    trackingNumber: string,
  ): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/tracking`, {
        carrier,
        trackingNumber,
      },
    );
  }

  confirmReturnReceived(orderId: number, returnId: number): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/confirm-receipt`, {},
    );
  }

  updateReturnExchange(orderId: number, returnId: number, productId: number): Observable<ReturnRequestResponse> {
    return this.http.patch<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/exchange`, { productId },
    );
  }

  refundReturnExchange(orderId: number, returnId: number): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/exchange/refund`, {},
    );
  }

  shipReturnExchange(
    orderId: number,
    returnId: number,
    carrier: string,
    trackingNumber: string,
  ): Observable<ReturnRequestResponse> {
    return this.http.post<ReturnRequestResponse>(
      `${this.apiUrl}/${orderId}/returns/${returnId}/exchange/shipped`, { carrier, trackingNumber },
    );
  }

  listAdminReturns(status: ReturnStatus | '', page: number): Observable<AdminReturnQueuePage> {
    return this.http.get<AdminReturnQueuePage>(`${environment.apiBaseUrl}/admin/returns`, {
      params: { status, page, size: 20 },
    });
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