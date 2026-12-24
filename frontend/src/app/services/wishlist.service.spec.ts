import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { WishlistService } from './wishlist.service';

describe('WishlistService', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: { token: () => 'wishlist-token', email: () => 'wishlist@example.com' },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads saved items and manages wishlist and stock-alert API state', () => {
    const wishlist = TestBed.inject(WishlistService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/wishlist`).flush([]);

    let savedName = '';
    wishlist.addProduct(12).subscribe((item) => (savedName = item.name));
    http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/wishlist/12`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(savedName).toBe('Restock item');
    expect(wishlist.isSaved(12)).toBe(true);

    wishlist.setStockAlert(12, true).subscribe();
    http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/stock-alert`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: false,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.isSubscribed(12)).toBe(true);

    wishlist.setPriceDropAlert(12, true).subscribe();
    http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/price-drop-alert`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.isPriceDropSubscribed(12)).toBe(true);

    wishlist.removeProduct(12).subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/wishlist/12`,
    }).flush(null);
    expect(wishlist.items()).toEqual([]);
  });
});
