import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { StoreCurrencyService } from '../services/store-currency.service';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product, ProductPriceHistory } from '../models/product.model';
import { CartService } from '../services/cart.service';
import { ProductReviewService } from '../services/product-review.service';
import { ProductService } from '../services/product.service';
import { WishlistService } from '../services/wishlist.service';
import { ProductQuestionService } from '../services/product-question.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';
import { ProductDetailComponent } from './product-detail.component';
import { RecommendationService } from '../services/recommendation.service';

describe('ProductDetailComponent', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: RecommendationService, useValue: { together: () => of({ source: 'POPULAR', products: [] }) } },
        { provide: ProductQuestionService, useValue: {
          getProductQuestions: () => of([]),
          submitQuestion: () => of({
            id: 8, productId: 1, status: 'PENDING', createdAt: '2026-12-24T00:00:00Z',
          }),
        } },
      ],
    });
  });
  const product: Product = {
    id: 1, sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 3,
    description: 'Comfortable chair', imageUrl: 'https://example.com/chair.png',
    category: { id: 8, name: 'Furniture' },
    averageRating: 5, reviewCount: 1,
  };
  const searchPage = { products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
  const priceHistoryFor = (item: Product, prices: number[] = [item.price]): ProductPriceHistory => {
    const points = prices.map((price, index) => ({
      id: item.id * 100 + index,
      price,
      recordedAt: `2026-12-${String(index + 1).padStart(2, '0')}T00:00:00Z`,
    }));
    return {
      productId: item.id,
      sku: item.sku,
      currentPrice: item.price,
      lowestRecordedPrice: Math.min(...prices),
      trackingStartedAt: points[0]?.recordedAt ?? null,
      totalRecords: points.length,
      truncated: false,
      points,
    };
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
    const searchProducts = vi.fn().mockReturnValue(of({
      ...searchPage,
      products: [
        product,
        { ...product, id: 2, sku: 'SIDE-TABLE', name: 'Side Table', averageRating: 3 },
        { ...product, id: 3, sku: 'LAMP', name: 'Lamp', averageRating: 4.8, reviewCount: 4 },
        { ...product, id: 4, sku: 'OUT-OF-STOCK', name: 'Unavailable Lamp', stockQuantity: 0, totalStock: 0 },
      ],
    }));
    const questionService = {
      getProductQuestions: vi.fn(() => of([])),
      submitQuestion: vi.fn(() => of({
        id: 8, productId: product.id, status: 'PENDING', createdAt: '2026-12-24T00:00:00Z',
      })),
    };
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '1' })) } },
        { provide: ProductService, useValue: {
          getProduct: () => of(product),
          getPriceHistory: () => of(priceHistoryFor(product)),
          searchProducts,
        } },
        { provide: ProductQuestionService, useValue: questionService },
        { provide: CartService, useValue: cart },
        { provide: WishlistService, useValue: wishlist },
        { provide: AuthService, useValue: { isAuthenticated: () => true, isAdmin: () => false, token: () => 'token' } },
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
    expect(questionService.getProductQuestions).toHaveBeenCalledWith(product.id);
    expect(searchProducts).toHaveBeenCalledWith({
      q: '', inStock: true, categoryId: 8, sort: 'name_asc', page: 0, size: 20,
    });
    expect(element.textContent).toContain('You may also like');
    expect(element.textContent).toContain('Lamp');
    expect(element.textContent).toContain('Side Table');
    expect(element.textContent).not.toContain('Unavailable Lamp');
    const recommendationNames = Array.from(
      element.querySelectorAll('section[aria-label="Related products"] a strong'),
    ).map((name) => name.textContent);
    expect(recommendationNames).toEqual(['Lamp', 'Side Table']);
    expect(element.querySelector('img')?.getAttribute('src')).toBe(product.imageUrl);
    const questionArea = element.querySelector<HTMLElement>(
      'section[aria-label="Product questions and answers"]',
    )!;
    const questionInput = questionArea.querySelector<HTMLTextAreaElement>('textarea')!;
    questionInput.value = 'Does this chair require assembly?';
    questionArea.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();
    expect(questionService.submitQuestion).toHaveBeenCalledWith(product.id, 'Does this chair require assembly?');
    expect(questionArea.textContent).toContain('submitted for review');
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
        { provide: ProductService, useValue: {
          getProduct,
          getPriceHistory: (id: number) => of(priceHistoryFor({ ...product, id })),
          searchProducts: () => of(searchPage),
        } },
        { provide: CartService, useValue: {
          addProduct: vi.fn(), loading: signal(false), syncing: signal(false),
          updating: signal(false), errorMessage: signal(null),
        } },
        { provide: WishlistService, useValue: { errorMessage: signal(null) } },
        { provide: AuthService, useValue: { isAuthenticated: () => false, isAdmin: () => false, token: () => null } },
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

  it('selects an option and adds its SKU and stock to the cart', async () => {
    sessionStorage.clear();
    const root = { ...product, hasVariants: true };
    const option = { ...product, id: 2, sku: 'CHAIR-BLUE', price: 25, stockQuantity: 2,
      parentProductId: 1, variantSize: 'M', variantColor: 'Blue' };
    const cart = {
      addProduct: vi.fn(), loading: signal(false), syncing: signal(false),
      updating: signal(false), errorMessage: signal(null),
    };
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '2' })) } },
        { provide: ProductService, useValue: {
          getProduct: (id: number) => of(id === 2 ? option : root),
          getVariants: () => of([root, option]),
          getPriceHistory: (id: number) => of(priceHistoryFor(id === option.id ? option : root)),
          searchProducts: () => of(searchPage),
        } },
        { provide: CartService, useValue: cart },
        { provide: WishlistService, useValue: { errorMessage: signal(null) } },
        { provide: AuthService, useValue: { isAuthenticated: () => false, isAdmin: () => false, token: () => null } },
        { provide: ProductReviewService, useValue: { getProductReviews: () => of({ reviews: [], totalReviews: 0 }) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    const giftCheckout = TestBed.inject(GiftRegistryCheckoutService);
    giftCheckout.stageClaim(1, { token: 'variant-gift-token', quantity: 2 });
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('CHAIR-BLUE');
    const select = element.querySelector<HTMLSelectElement>('select')!;
    select.value = '2';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(element.textContent).toContain('CHAIR-BLUE');
    expect(element.textContent).toContain('In stock (2)');
    element.querySelector<HTMLButtonElement>('article button')!.click();
    expect(cart.addProduct).toHaveBeenCalledWith(option, 2);
    expect(giftCheckout.tokensForCart([{ productId: option.id, quantity: 2 }])).toEqual([
      'variant-gift-token',
    ]);
    sessionStorage.clear();
  });

  it('shows price history for the selected SKU rather than its product default', async () => {
    const root = { ...product, hasVariants: true };
    const option = {
      ...product,
      id: 2,
      sku: 'CHAIR-BLUE',
      price: 18,
      parentProductId: root.id,
      variantSize: 'M',
      variantColor: 'Blue',
    };
    const getPriceHistory = vi.fn((id: number) =>
      of(id === option.id ? priceHistoryFor(option, [25, 19, 18]) : priceHistoryFor(root)),
    );
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '1' })) } },
        { provide: ProductService, useValue: {
          getProduct: () => of(root),
          getVariants: () => of([root, option]),
          getPriceHistory,
          searchProducts: () => of(searchPage),
        } },
        { provide: CartService, useValue: {
          addProduct: vi.fn(), loading: signal(false), syncing: signal(false), updating: signal(false),
        } },
        { provide: WishlistService, useValue: { errorMessage: signal(null) } },
        { provide: AuthService, useValue: { isAuthenticated: () => false, isAdmin: () => false, token: () => null } },
        { provide: ProductReviewService, useValue: {
          getProductReviews: () => of({ reviews: [], totalReviews: 0 }),
        } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    const select = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value = String(option.id);
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(getPriceHistory).toHaveBeenCalledWith(option.id);
    expect(fixture.componentInstance.priceHistory()?.productId).toBe(option.id);
    expect(fixture.componentInstance.priceHistory()?.lowestRecordedPrice).toBe(18);
    expect(fixture.nativeElement.textContent).toContain('Lowest recorded price');
    expect(fixture.nativeElement.querySelector('svg[aria-label="Price history chart for CHAIR-BLUE"]')).not.toBeNull();
  });

  it('lets an administrator create an option and reloads the choices', async () => {
    const option = { ...product, id: 2, sku: 'CHAIR-BLUE', price: 25, stockQuantity: 2,
      parentProductId: 1, variantSize: 'M', variantColor: 'Blue' };
    const getVariants = vi.fn().mockReturnValueOnce(of([product])).mockReturnValue(of([product, option]));
    const createVariant = vi.fn(() => of(option));
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '1' })) } },
        { provide: ProductService, useValue: {
          getProduct: () => of(product), getVariants, createVariant,
          getPriceHistory: (id: number) => of(priceHistoryFor(id === option.id ? option : product)),
          searchProducts: () => of(searchPage),
        } },
        { provide: CartService, useValue: {
          addProduct: vi.fn(), loading: signal(false), syncing: signal(false), updating: signal(false),
        } },
        { provide: WishlistService, useValue: { errorMessage: signal(null) } },
        { provide: AuthService, useValue: { isAuthenticated: () => false, isAdmin: () => true, token: () => null } },
        { provide: ProductReviewService, useValue: { getProductReviews: () => of({ reviews: [], totalReviews: 0 }) } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    const form = fixture.nativeElement.querySelector('form') as HTMLFormElement;
    const inputs = form.querySelectorAll<HTMLInputElement>('input');
    ['CHAIR-BLUE', 'M', 'Blue', '25', '2'].forEach((value, i) => inputs[i].value = value);
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();
    expect(createVariant).toHaveBeenCalledWith(1, {
      sku: 'CHAIR-BLUE', size: 'M', color: 'Blue', price: 25, stockQuantity: 2,
    });
    expect(getVariants).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.textContent).toContain('Size: M, Color: Blue');
  });

  it('lets a signed-in shopper manage an alert for the selected out-of-stock option', async () => {
    const root = { ...product, stockQuantity: 0, hasVariants: true };
    const option = {
      ...product,
      id: 2,
      sku: 'CHAIR-BLUE',
      stockQuantity: 0,
      parentProductId: root.id,
      variantSize: 'M',
      variantColor: 'Blue',
    };
    const getVariantStockAlert = vi.fn(() => of({
      variantId: option.id,
      notifyWhenAvailable: false,
    }));
    const setVariantStockAlert = vi.fn((_productId: number, _variantId: number, notify: boolean) =>
      of({ variantId: option.id, notifyWhenAvailable: notify }),
    );
    const getVariantPriceDropAlert = vi.fn(() => of({
      variantId: option.id,
      notifyOnPriceDrop: false,
    }));
    const setVariantPriceDropAlert = vi.fn((_productId: number, _variantId: number, notify: boolean) =>
      of({ variantId: option.id, notifyOnPriceDrop: notify }),
    );
    await TestBed.configureTestingModule({
      imports: [ProductDetailComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '1' })) } },
        { provide: ProductService, useValue: {
          getProduct: () => of(root),
          getVariants: () => of([root, option]),
          getPriceHistory: (id: number) => of(priceHistoryFor(id === option.id ? option : root)),
          searchProducts: () => of(searchPage),
        } },
        { provide: CartService, useValue: {
          addProduct: vi.fn(), loading: signal(false), syncing: signal(false), updating: signal(false),
        } },
        { provide: WishlistService, useValue: {
          loading: signal(false),
          errorMessage: signal(null),
          isSaved: () => false,
          getVariantStockAlert,
          setVariantStockAlert,
          getVariantPriceDropAlert,
          setVariantPriceDropAlert,
        } },
        { provide: AuthService, useValue: { isAuthenticated: () => true, isAdmin: () => false, token: () => 'token' } },
        { provide: ProductReviewService, useValue: {
          getProductReviews: () => of({ reviews: [], totalReviews: 0 }),
        } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductDetailComponent);
    fixture.detectChanges();
    const select = fixture.nativeElement.querySelector('select') as HTMLSelectElement;
    select.value = String(option.id);
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(getVariantStockAlert).toHaveBeenCalledWith(root.id, option.id);
    expect(getVariantPriceDropAlert).toHaveBeenCalledWith(root.id, option.id);
    const alertButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Notify me for this option'));
    alertButton?.click();
    fixture.detectChanges();
    expect(setVariantStockAlert).toHaveBeenCalledWith(root.id, option.id, true);
    expect(fixture.nativeElement.textContent).toContain('Cancel alert for this option');
    const priceAlertButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Notify me if this option drops in price'));
    priceAlertButton?.click();
    fixture.detectChanges();
    expect(setVariantPriceDropAlert).toHaveBeenCalledWith(root.id, option.id, true);
    expect(fixture.nativeElement.textContent).toContain('Cancel price alert for this option');
  });
});
