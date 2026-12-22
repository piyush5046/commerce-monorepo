import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product } from '../models/product.model';
import { CartService } from '../services/cart.service';
import { ProductReviewService } from '../services/product-review.service';
import { ProductService } from '../services/product.service';
import { WishlistService } from '../services/wishlist.service';
import { ProductDetailComponent } from './product-detail.component';

describe('ProductDetailComponent', () => {
  const product: Product = {
    id: 1, sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 3,
    description: 'Comfortable chair', imageUrl: 'https://example.com/chair.png',
    category: { id: 8, name: 'Furniture' },
    averageRating: 5, reviewCount: 1,
  };

  it('displays details and approved reviews and supports cart and wishlist actions', async () => {
    const saved = signal(false);
    const cart = {
      addProduct: vi.fn(), loading: signal(false), syncing: signal(false),
      updating: signal(false), errorMessage: signal(null),
    };
    const wishlist = {
      loading: signal(false), errorMessage: signal(null),
      isSaved: () => saved(),
      addProduct: vi.fn(() => { saved.set(true); return of({}); }),
      removeProduct: vi.fn(() => { saved.set(false); return of(undefined); }),
    };
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '1' })) } },
        { provide: ProductService, useValue: { getProduct: () => of(product) } },
        { provide: CartService, useValue: cart },
        { provide: WishlistService, useValue: wishlist },
        { provide: AuthService, useValue: { isAuthenticated: () => true } },
        {
          provide: ProductReviewService,
          useValue: { getProductReviews: () => of({
            reviews: [{ id: 1, productId: 1, rating: 5, reviewText: 'Excellent', verifiedPurchase: true,
              createdAt: '2026-01-01T00:00:00Z' }],
            totalReviews: 1,
          }) },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Comfortable chair');
    expect(element.textContent).toContain('Category: Furniture');
    expect(element.textContent).toContain('Excellent');
    expect(element.textContent).toContain('Verified purchase');
    expect(element.querySelector('img')?.getAttribute('src')).toBe(product.imageUrl);
    const buttons = element.querySelectorAll<HTMLButtonElement>('article button');
    buttons[0].click();
    buttons[1].click();
    expect(cart.addProduct).toHaveBeenCalledWith(product);
    expect(wishlist.addProduct).toHaveBeenCalledWith(1);
    fixture.detectChanges();
    expect(buttons[1].textContent).toContain('Remove from wishlist');
    buttons[1].click();
    expect(wishlist.removeProduct).toHaveBeenCalledWith(1);
    element.querySelector('img')?.dispatchEvent(new Event('error'));
    fixture.detectChanges();
    expect(element.textContent).toContain('No product image available.');
  });

  it('ignores stale requests, handles missing products, and retries review errors', async () => {
    const params = new BehaviorSubject(convertToParamMap({ id: '1' }));
    const requests: Subject<Product>[] = [];
    const getProduct = vi.fn((_id: number) => {
      const request = new Subject<Product>();
      requests.push(request);
      return request;
    });
    const getReviews = vi.fn()
      .mockReturnValueOnce(throwError(() => new Error('unavailable')))
      .mockReturnValue(of({ reviews: [], totalReviews: 0 }));
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: params } },
        { provide: ProductService, useValue: { getProduct } },
        { provide: CartService, useValue: {
          addProduct: vi.fn(), loading: signal(false), syncing: signal(false),
          updating: signal(false), errorMessage: signal(null),
        } },
        { provide: WishlistService, useValue: { errorMessage: signal(null) } },
        { provide: AuthService, useValue: { isAuthenticated: () => false } },
        { provide: ProductReviewService, useValue: { getProductReviews: getReviews } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    params.next(convertToParamMap({ id: '2' }));
    requests[0].next(product);
    expect(fixture.componentInstance.product()).toBeNull();
    requests[1].next({ ...product, id: 2, stockQuantity: 0, imageUrl: null });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Out of stock');
    expect(element.querySelector<HTMLButtonElement>('article button')?.disabled).toBe(true);
    expect(element.textContent).toContain('Could not load product reviews.');
    fixture.componentInstance.loadReviews(2);
    fixture.detectChanges();
    expect(element.textContent).toContain('No approved reviews yet.');
    params.next(convertToParamMap({ id: '3' }));
    requests[2].error({ status: 404 });
    fixture.detectChanges();
    expect(element.textContent).toContain('Product not found.');
    params.next(convertToParamMap({ id: 'invalid' }));
    fixture.detectChanges();
    expect(element.textContent).toContain('Invalid product.');
    expect(getProduct).toHaveBeenCalledTimes(3);
  });
});
