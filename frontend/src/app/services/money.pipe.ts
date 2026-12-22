import { formatNumber } from '@angular/common';
import { inject, Pipe, PipeTransform } from '@angular/core';
import { StoreCurrencyService } from './store-currency.service';

@Pipe({ name: 'money', standalone: true, pure: false })
export class MoneyPipe implements PipeTransform {
  private readonly store = inject(StoreCurrencyService);

  transform(value: number, currency?: string | null): string {
    const code = arguments.length > 1 ? currency : this.store.currency();
    return `${code ?? 'Currency unknown'} ${formatNumber(value, 'en-US', '1.2-2')}`;
  }
}
