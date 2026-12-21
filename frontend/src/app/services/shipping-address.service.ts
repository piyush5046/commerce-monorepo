import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { ShippingAddress, ShippingAddressInput } from '../models/shipping-address.model';

@Injectable({ providedIn: 'root' })
export class ShippingAddressService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/addresses`;

  getAddresses(): Observable<ShippingAddress[]> {
    return this.http.get<ShippingAddress[]>(this.apiUrl);
  }

  createAddress(input: ShippingAddressInput): Observable<ShippingAddress> {
    return this.http.post<ShippingAddress>(this.apiUrl, input);
  }

  updateAddress(id: number, input: ShippingAddressInput): Observable<ShippingAddress> {
    return this.http.put<ShippingAddress>(`${this.apiUrl}/${id}`, input);
  }

  setDefaultAddress(id: number): Observable<ShippingAddress> {
    return this.http.patch<ShippingAddress>(`${this.apiUrl}/${id}/default`, {});
  }

  deleteAddress(id: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}
