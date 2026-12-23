import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export type ShipmentExceptionFilter = 'OPEN' | 'RESOLVED';

export interface AdminShipmentException {
  id: number;
  orderId: number;
  orderNumber: string;
  carrier: string;
  trackingNumber: string;
  trackingUrl: string | null;
  occurredAt: string;
  location: string | null;
  resolvedAt: string | null;
  resolutionNote: string | null;
  resolvedBy: string | null;
}

export interface AdminShipmentExceptionPage {
  items: AdminShipmentException[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

@Injectable({ providedIn: 'root' })
export class AdminShipmentExceptionService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/shipment-exceptions`;

  list(status: ShipmentExceptionFilter, page: number): Observable<AdminShipmentExceptionPage> {
    return this.http.get<AdminShipmentExceptionPage>(this.url, {
      params: { status, page, size: 20 },
    });
  }

  resolve(id: number, resolutionNote: string): Observable<AdminShipmentException> {
    return this.http.put<AdminShipmentException>(
      `${this.url}/${id}/resolve`,
      { resolutionNote },
    );
  }
}
