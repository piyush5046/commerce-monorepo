import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { AdminGiftRegistrySettingsService } from './admin-gift-registry-settings.service';

describe('AdminGiftRegistrySettingsService', () => {
  it('loads and updates the reservation hold duration', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const service = TestBed.inject(AdminGiftRegistrySettingsService);
    const http = TestBed.inject(HttpTestingController);
    const url = `${environment.apiBaseUrl}/admin/gift-registry/settings`;

    service.getSettings().subscribe();
    http.expectOne({ method: 'GET', url }).flush({ reservationHoldHours: 24 });
    service.updateSettings(36).subscribe();
    const update = http.expectOne({ method: 'PUT', url });
    expect(update.request.body).toEqual({ reservationHoldHours: 36 });
    update.flush({ reservationHoldHours: 36 });
    http.verify();
  });
});
