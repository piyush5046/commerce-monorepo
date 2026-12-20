import { HttpClient, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { PaymentRequest, PaymentResponse } from '../models/payment.model';

@Injectable({ providedIn: 'root' })
export class PaymentService {
  private readonly http = inject(HttpClient);

  payOrder(orderId: number, payload: PaymentRequest, idempotencyKey: string): Observable<PaymentResponse> {
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<PaymentResponse>(
      `${environment.apiBaseUrl}/orders/${orderId}/payments`,
      payload,
      { headers }
    );
  }

  getPayment(orderId: number): Observable<PaymentResponse> {
    return this.http.get<PaymentResponse>(`${environment.apiBaseUrl}/orders/${orderId}/payments`);
  }
}