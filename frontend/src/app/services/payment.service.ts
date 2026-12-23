import { HttpClient, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { PaymentRequest, PaymentResponse } from '../models/payment.model';

@Injectable({ providedIn: 'root' })
export class PaymentService {
  private readonly http = inject(HttpClient);

  payOrder(orderId: number, payload: PaymentRequest, idempotencyKey: string, guestToken?: string): Observable<PaymentResponse> {
    let headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    if (guestToken) headers = headers.set('X-Guest-Order-Token', guestToken);
    return this.http.post<PaymentResponse>(
      `${environment.apiBaseUrl}/orders/${orderId}/payments`,
      payload,
      { headers }
    );
  }

  getPayment(orderId: number, guestToken?: string): Observable<PaymentResponse> {
    const headers = guestToken ? new HttpHeaders({ 'X-Guest-Order-Token': guestToken }) : undefined;
    return this.http.get<PaymentResponse>(`${environment.apiBaseUrl}/orders/${orderId}/payments`, { headers });
  }
}