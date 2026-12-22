import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { environment } from '../../environments/environment';

@Injectable({ providedIn: 'root' })
export class StoreCurrencyService {
  private readonly http = inject(HttpClient);
  readonly currency = signal<string | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  constructor() { this.refresh(); }

  refresh(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    this.currency.set(null);
    this.http.get<{ currency?: unknown } | null>(`${environment.apiBaseUrl}/store/currency`).subscribe({
      next: result => {
        this.loading.set(false);
        if (typeof result?.currency !== 'string' || !/^[A-Z]{3}$/.test(result.currency)) {
          this.error.set('Store currency is invalid. Please try again.');
          return;
        }
        this.currency.set(result.currency);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Could not load the store currency. Please retry.');
      },
    });
  }
}
