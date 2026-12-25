import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import {
  AbandonedCartPreferences, AccountProfile, ShipmentNotificationPreferences,
} from '../models/account.model';
import { AuthService } from '../auth/auth.service';
import { AccountService } from '../services/account.service';
import { AccountComponent } from './account.component';
import { RecommendationService } from '../services/recommendation.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';

describe('AccountComponent shipment preferences', () => {
  const profile: AccountProfile = {
    email: 'customer@example.com',
    displayName: 'Customer',
    role: 'CUSTOMER',
    createdAt: '2026-01-01T10:00:00Z',
    emailVerified: true,
  };
  const defaults: ShipmentNotificationPreferences = {
    outForDeliveryEmails: true,
    deliveryExceptionEmails: true,
    deliveryExceptionResolutionEmails: true,
    estimatedDeliveryEmails: true,
  };
  const cartReminderDefaults: AbandonedCartPreferences = { enabled: false };

  it('loads preferences and saves shipment alert choices', async () => {
    const accountService = {
      getProfile: vi.fn().mockReturnValue(of(profile)),
      getShipmentNotificationPreferences: vi.fn().mockReturnValue(of(defaults)),
      updateShipmentNotificationPreferences: vi.fn().mockImplementation(value => of(value)),
      getAbandonedCartPreferences: vi.fn().mockReturnValue(of(cartReminderDefaults)),
      updateAbandonedCartPreferences: vi.fn().mockImplementation(enabled => of({ enabled })),
    };
    await TestBed.configureTestingModule({
      imports: [AccountComponent],
      providers: [
        { provide: AccountService, useValue: accountService },
        { provide: AuthService, useValue: { acceptAuthResponse: vi.fn(), token: () => 'token' } },
        { provide: RecommendationService, useValue: { personalized: () => of({ source: 'POPULAR', products: [] }) } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        provideRouter([]),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AccountComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(accountService.getShipmentNotificationPreferences).toHaveBeenCalledOnce();
    expect(accountService.getAbandonedCartPreferences).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.textContent).toContain('Essential order and payment updates are not affected.');
    expect(fixture.nativeElement.querySelector('input[name="outForDeliveryEmails"]').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('input[name="deliveryExceptionResolutionEmails"]').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('input[name="estimatedDeliveryEmails"]').checked).toBe(true);
    expect(fixture.nativeElement.querySelector('input[name="abandonedCartEmails"]').checked).toBe(false);

    fixture.componentInstance.outForDeliveryEmails = false;
    fixture.componentInstance.deliveryExceptionEmails = true;
    fixture.componentInstance.deliveryExceptionResolutionEmails = false;
    fixture.componentInstance.estimatedDeliveryEmails = false;
    fixture.componentInstance.saveShipmentNotificationPreferences();
    fixture.detectChanges();

    expect(accountService.updateShipmentNotificationPreferences).toHaveBeenCalledWith({
      outForDeliveryEmails: false,
      deliveryExceptionEmails: true,
      deliveryExceptionResolutionEmails: false,
      estimatedDeliveryEmails: false,
    });
    expect(fixture.nativeElement.textContent).toContain('Shipment email preferences saved.');

    fixture.componentInstance.abandonedCartEmails = true;
    fixture.componentInstance.saveAbandonedCartPreferences();
    fixture.detectChanges();
    expect(accountService.updateAbandonedCartPreferences).toHaveBeenCalledWith(true);
    expect(fixture.nativeElement.textContent).toContain('Abandoned-cart reminder preference saved.');
  });

  it('does not show editable defaults when loading preferences fails', async () => {
    const accountService = {
      getProfile: vi.fn().mockReturnValue(of(profile)),
      getShipmentNotificationPreferences: vi.fn().mockReturnValue(
        throwError(() => ({ error: { message: 'Preferences unavailable' } })),
      ),
      updateShipmentNotificationPreferences: vi.fn(),
      getAbandonedCartPreferences: vi.fn().mockReturnValue(of(cartReminderDefaults)),
      updateAbandonedCartPreferences: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [AccountComponent],
      providers: [
        { provide: AccountService, useValue: accountService },
        { provide: AuthService, useValue: { acceptAuthResponse: vi.fn(), token: () => 'token' } },
        { provide: RecommendationService, useValue: { personalized: () => of({ source: 'POPULAR', products: [] }) } },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        provideRouter([]),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AccountComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Preferences unavailable');
    expect(fixture.nativeElement.querySelector('input[name="outForDeliveryEmails"]')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Retry loading preferences');
  });
});
