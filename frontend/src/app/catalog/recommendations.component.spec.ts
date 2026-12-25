import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product } from '../models/product.model';
import { RecommendationService, Recommendations } from '../services/recommendation.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { RecommendationsComponent } from './recommendations.component';

describe('RecommendationsComponent', () => {
  const product: Product = {
    id: 2, sku: 'SKU-2', name: 'Lamp', price: 12, stockQuantity: 2,
    averageRating: 4, reviewCount: 1, description: null, imageUrl: null, category: null,
  };
  const token = signal<string | null>(null);
  let recommendations: {
    personalized: ReturnType<typeof vi.fn>;
    together: ReturnType<typeof vi.fn>;
  };

  beforeEach(() => {
    token.set(null);
    recommendations = {
      personalized: vi.fn(),
      together: vi.fn(),
    };
    TestBed.configureTestingModule({
      imports: [RecommendationsComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { token } },
        { provide: RecommendationService, useValue: recommendations },
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
      ],
    });
  });

  it('labels fallback results and refreshes when the account changes', () => {
    recommendations.personalized
      .mockReturnValueOnce(of({ source: 'POPULAR', products: [product] }))
      .mockReturnValueOnce(of({ source: 'PERSONALIZED', products: [product] }));
    const fixture = TestBed.createComponent(RecommendationsComponent);
    fixture.componentRef.setInput('mode', 'personalized');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Top-rated products');
    expect(fixture.nativeElement.textContent).toContain('Lamp');
    expect(fixture.nativeElement.querySelector('a').getAttribute('href')).toBe('/products/2');

    token.set('new-session');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Recommended for you');
    expect(recommendations.personalized).toHaveBeenCalledTimes(2);
  });

  it('cancels stale cart requests, deduplicates IDs, and retries failures', () => {
    const stale = new Subject<Recommendations>();
    recommendations.together
      .mockReturnValueOnce(stale)
      .mockReturnValueOnce(throwError(() => new Error('unavailable')))
      .mockReturnValueOnce(of({ source: 'TOGETHER', products: [product] }));
    const fixture = TestBed.createComponent(RecommendationsComponent);
    fixture.componentRef.setInput('mode', 'together');
    fixture.componentRef.setInput('productIds', [1, 1]);
    fixture.detectChanges();
    expect(recommendations.together).toHaveBeenCalledWith([1]);

    fixture.componentRef.setInput('productIds', [3]);
    fixture.detectChanges();
    stale.next({ source: 'POPULAR', products: [product] });
    expect(fixture.nativeElement.textContent).toContain('Could not load recommendations.');
    expect(fixture.nativeElement.textContent).not.toContain('Lamp');

    fixture.nativeElement.querySelector('button').click();
    fixture.detectChanges();
    expect(recommendations.together).toHaveBeenLastCalledWith([3]);
    expect(fixture.nativeElement.textContent).toContain('Frequently bought together');
  });

  it('does not request recommendations for oversized carts', () => {
    const fixture = TestBed.createComponent(RecommendationsComponent);
    fixture.componentRef.setInput('mode', 'together');
    fixture.componentRef.setInput('productIds', Array.from({ length: 101 }, (_, index) => index + 1));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('up to 100 distinct items');
    expect(recommendations.together).not.toHaveBeenCalled();
  });
});
