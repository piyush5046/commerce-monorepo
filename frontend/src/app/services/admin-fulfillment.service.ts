import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface FulfillmentItem {
  id: number;
  sku: string;
  productName: string;
  variantSize: string | null;
  variantColor: string | null;
  quantity: number;
  packed: boolean;
}

export interface FulfillmentOrder {
  id: number;
  orderNumber: string;
  createdAt: string;
  shippingOptionCode: string;
  items: FulfillmentItem[];
}

export interface FulfillmentQueue {
  orders: FulfillmentOrder[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

@Injectable({ providedIn: 'root' })
export class AdminFulfillmentService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/orders/fulfillment`;

  list(page: number): Observable<FulfillmentQueue> {
    return this.http.get<FulfillmentQueue>(this.url, { params: { page, size: 20 } });
  }

  updateItem(orderId: number, item: FulfillmentItem, packed: boolean): Observable<FulfillmentOrder> {
    return this.http.put<FulfillmentOrder>(`${this.url}/${orderId}/items/${item.id}`, {
      expectedPacked: item.packed, packed,
    });
  }
}
