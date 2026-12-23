import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { BuyAgainPreview } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { BuyAgainComponent } from './buy-again.component';

describe('BuyAgainComponent', () => {
  const preview: BuyAgainPreview = {
    originalCurrency: 'USD', cartVersion: 3, items: [
      { orderItemId: 1, productId: 2, name: 'Chair', sku: 'BLUE', size: 'M', color: 'Blue',
        quantity: 2, originalPrice: 10, currentPrice: 12, availableStock: 5, inCart: 1, available: true },
      { orderItemId: 2, productId: 3, name: 'Desk', sku: 'DESK', size: null, color: null,
        quantity: 1, originalPrice: 4, currentPrice: 4, availableStock: 0, inCart: 0, available: false },
    ],
  };

  it('shows price changes and unavailable lines, then adds selected lines only', async () => {
    const request = new Subject<void>();
    const cart = { previewBuyAgain: vi.fn(() => of(preview)), buyAgain: vi.fn(() => request) };
    await TestBed.configureTestingModule({
      imports: [BuyAgainComponent],
      providers: [provideRouter([]), { provide: CartService, useValue: cart },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(BuyAgainComponent);
    fixture.componentRef.setInput('orderId', 7);
    fixture.detectChanges();
    fixture.componentInstance.open();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Price changed');
    expect(el.textContent).toContain('Not enough stock');
    expect(el.textContent).toContain('Size: M');
    expect(el.querySelectorAll('input')[1].disabled).toBe(true);
    fixture.componentInstance.add();
    fixture.componentInstance.add();
    expect(cart.buyAgain).toHaveBeenCalledOnce();
    expect(cart.buyAgain).toHaveBeenCalledWith(7, preview, [1]);
    request.next();
    request.complete();
    fixture.detectChanges();
    expect(el.textContent).toContain('Selected items added');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/checkout');
  });

  it('requires another review after a failed addition', async () => {
    const cart = { previewBuyAgain: vi.fn(() => of(preview)),
      buyAgain: vi.fn(() => throwError(() => ({ status: 409 }))) };
    await TestBed.configureTestingModule({
      imports: [BuyAgainComponent],
      providers: [provideRouter([]), { provide: CartService, useValue: cart },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(BuyAgainComponent);
    fixture.componentRef.setInput('orderId', 7);
    fixture.detectChanges();
    fixture.componentInstance.open();
    fixture.componentInstance.add();
    expect(fixture.componentInstance.preview()).toBeNull();
    expect(fixture.componentInstance.error()).toContain('check the cart and review again');
    fixture.componentInstance.add();
    expect(cart.buyAgain).toHaveBeenCalledOnce();
  });
});
