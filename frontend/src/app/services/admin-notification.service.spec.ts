import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { AdminNotificationService } from './admin-notification.service';

describe('AdminNotificationService', () => {
  it('sends filters and the confirmed retry generation', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(AdminNotificationService);
    const http = TestBed.inject(HttpTestingController);
    const base = `${environment.apiBaseUrl}/admin/notifications`;
    service.list({ status: 'FAILED', from: '2026-01-01', to: '2026-01-31' }, 1).subscribe();
    const list = http.expectOne(req => req.url === base);
    expect(list.request.params.get('status')).toBe('FAILED');
    expect(list.request.params.get('from')).toBe('2026-01-01');
    expect(list.request.params.get('to')).toBe('2026-01-31');
    expect(list.request.params.get('page')).toBe('1');
    list.flush({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
    service.retry(8, 2).subscribe();
    const retry = http.expectOne(`${base}/8/retry`);
    expect(retry.request.method).toBe('POST');
    expect(retry.request.body).toEqual({ retryGeneration: 2, confirmed: true });
    retry.flush(null, { status: 204, statusText: 'No Content' });
    http.verify();
  });
});
