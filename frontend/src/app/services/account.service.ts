import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../environments/environment';
import { AuthResponse } from '../models/auth.model';
import {
  AbandonedCartPreferences, AccountProfile, ShipmentNotificationPreferences,
} from '../models/account.model';

@Injectable({ providedIn: 'root' })
export class AccountService {
  private readonly http = inject(HttpClient);
  private readonly accountUrl = `${environment.apiBaseUrl}/account`;
  private readonly authUrl = `${environment.apiBaseUrl}/auth`;

  getProfile() {
    return this.http.get<AccountProfile>(this.accountUrl);
  }

  updateProfile(displayName: string) {
    return this.http.put<AccountProfile>(this.accountUrl, { displayName });
  }

  getShipmentNotificationPreferences() {
    return this.http.get<ShipmentNotificationPreferences>(`${this.accountUrl}/notification-preferences/shipment`);
  }

  updateShipmentNotificationPreferences(preferences: ShipmentNotificationPreferences) {
    return this.http.put<ShipmentNotificationPreferences>(
      `${this.accountUrl}/notification-preferences/shipment`,
      preferences,
    );
  }

  getAbandonedCartPreferences() {
    return this.http.get<AbandonedCartPreferences>(
      `${this.accountUrl}/notification-preferences/abandoned-cart`,
    );
  }

  updateAbandonedCartPreferences(enabled: boolean) {
    return this.http.put<AbandonedCartPreferences>(
      `${this.accountUrl}/notification-preferences/abandoned-cart`,
      { enabled },
    );
  }

  changePassword(currentPassword: string, newPassword: string) {
    return this.http.put<AuthResponse>(`${this.accountUrl}/password`, { currentPassword, newPassword });
  }

  requestPasswordReset(email: string) {
    return this.http.post<void>(`${this.authUrl}/password-reset`, { email });
  }

  completePasswordReset(token: string, newPassword: string) {
    return this.http.post<void>(`${this.authUrl}/password-reset/complete`, { token, newPassword });
  }

  requestGuestOrderClaim(guestAccessToken: string) {
    return this.http.post<void>(`${this.accountUrl}/guest-orders/claim`, { guestAccessToken });
  }

  completeGuestOrderClaim(token: string) {
    return this.http.post<void>(`${environment.apiBaseUrl}/guest-order-claims/complete`, { token });
  }
}
