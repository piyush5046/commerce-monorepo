import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export interface GiftRegistrySettings {
  reservationHoldHours: number;
}

@Injectable({ providedIn: 'root' })
export class AdminGiftRegistrySettingsService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/gift-registry/settings`;

  getSettings(): Observable<GiftRegistrySettings> {
    return this.http.get<GiftRegistrySettings>(this.url);
  }

  updateSettings(reservationHoldHours: number): Observable<GiftRegistrySettings> {
    return this.http.put<GiftRegistrySettings>(this.url, { reservationHoldHours });
  }
}
