import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Coupon } from '../models/order.model';

export interface CouponCreateRequest {
  code: string;
  type: Coupon['type'];
  value: number;
  expiresAt: string | null;
  maxRedemptions: number | null;
}

@Injectable({ providedIn: 'root' })
export class AdminCouponService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/admin/coupons`;

  getCoupons(): Observable<Coupon[]> {
    return this.http.get<Coupon[]>(this.apiUrl);
  }

  createCoupon(request: CouponCreateRequest): Observable<Coupon> {
    return this.http.post<Coupon>(this.apiUrl, request);
  }

  setActive(id: number, active: boolean): Observable<Coupon> {
    return this.http.patch<Coupon>(`${this.apiUrl}/${id}/active`, { active });
  }
}
