import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { MoneyPipe } from './money.pipe';
import { StoreCurrencyService } from './store-currency.service';

describe('Store currency', () => {
  it('reports loading failures and retries without guessing the currency', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(StoreCurrencyService);
    const http = TestBed.inject(HttpTestingController);
    const pipe = TestBed.runInInjectionContext(() => new MoneyPipe());
    const request = http.expectOne(`${environment.apiBaseUrl}/store/currency`);
    expect(pipe.transform(12)).toBe('Currency unknown 12.00');
    request.flush('unavailable', { status: 503, statusText: 'Unavailable' });
    expect(service.error()).toContain('Could not load');
    expect(pipe.transform(12, null)).toBe('Currency unknown 12.00');
    service.refresh();
    http.expectOne(`${environment.apiBaseUrl}/store/currency`).flush({ currency: 'EUR' });
    expect(service.error()).toBeNull();
    expect(pipe.transform(12)).toBe('EUR 12.00');
    expect(pipe.transform(12, 'USD')).toBe('USD 12.00');
    expect(pipe.transform(12, null)).toBe('Currency unknown 12.00');
    expect(pipe.transform(12, undefined)).toBe('Currency unknown 12.00');
    http.verify();
  });
});
