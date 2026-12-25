import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { StoreCurrencyService } from '../services/store-currency.service';
import { provideRouter } from '@angular/router';
import { Observable, of, Subject, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product, ProductSearchFilters, ProductSearchPage } from '../models/product.model';
import { CartService } from '../services/cart.service';
import { ProductService } from '../services/product.service';
import { ProductReviewService } from '../services/product-review.service';
import { WishlistService } from '../services/wishlist.service';
import { CategoryService } from '../services/category.service';
import { Category } from '../models/category.model';
import { CatalogTableComponent } from './catalog-table.component';
import { ProductComparisonService } from './product-comparison.service';
import { RecommendationService } from '../services/recommendation.service';

describe('CatalogTableComponent role controls', () => {
  const product: Product = {
    id: 1,
    sku: 'SKU-1',
    name: 'Test Product',
    price: 10,
    stockQuantity: 5,
    averageRating: 0,
    reviewCount: 0,
    description: null,
    imageUrl: null,
    category: null,
  };

  async function renderAs(
    isAdmin: boolean,
    searchProducts: (filters: ProductSearchFilters) => Observable<ProductSearchPage> =
      () => of({ products: [product], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
    getCategories: () => Observable<Category[]> = () => of([{ id: 8, name: 'Furniture' }]),
  ) {
    await TestBed.configureTestingModule({
      imports: [CatalogTableComponent],
      providers: [
        provideRouter([]),
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        {
          provide: AuthService,
          useValue: { isAdmin: () => isAdmin, isAuthenticated: () => false, token: () => null },
        },
        { provide: RecommendationService, useValue: { personalized: () => of({ source: 'POPULAR', products: [] }) } },
        {
          provide: CartService,
          useValue: {
            addProduct: () => undefined,
            loading: () => false,
            syncing: () => false,
            updating: () => false,
          },
        },
        { provide: ProductService, useValue: { searchProducts } },
        { provide: CategoryService, useValue: {
          getCategories,
          createCategory: (name: string) => of({ id: 9, name }),
        } },
        {
          provide: ProductReviewService,
          useValue: { getProductReviews: () => of({ reviews: [], totalReviews: 0 }) },
        },
        {
          provide: WishlistService,
          useValue: {
            items: () => [],
            loading: () => false,
            errorMessage: () => null,
            isSaved: () => false,
            isSubscribed: () => false,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(CatalogTableComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('shows product management controls to admins', async () => {
    const element = (await renderAs(true)).nativeElement as HTMLElement;

    expect(element.querySelector('app-product-form')).toBeTruthy();
    expect(element.textContent).toContain('Edit');
    expect(element.textContent).toContain('Delete');
  });

  it('hides product management controls from customers', async () => {
    const element = (await renderAs(false)).nativeElement as HTMLElement;

    expect(element.querySelector('app-product-form')).toBeNull();
    expect(element.textContent).not.toContain('Edit');
    expect(element.textContent).not.toContain('Delete');
    expect(element.textContent).toContain('Add to Cart');
  });

  it('allows shoppers to add catalog products to comparison', async () => {
    const fixture = await renderAs(false);
    const element = fixture.nativeElement as HTMLElement;
    const compareButton = Array.from(element.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Compare');

    expect(compareButton).toBeDefined();
    compareButton?.click();
    fixture.detectChanges();

    const comparison = TestBed.inject(ProductComparisonService);
    expect(comparison.products().map(item => item.id)).toEqual([product.id]);
    expect(element.textContent).toContain('Remove comparison');
  });

  it('lets admins create categories for product assignment', async () => {
    const fixture = await renderAs(true);
    const element = fixture.nativeElement as HTMLElement;
    const form = element.querySelector<HTMLFormElement>('form')!;
    const input = form.querySelector<HTMLInputElement>('input')!;
    expect(form.querySelector<HTMLButtonElement>('button')?.disabled).toBe(false);
    input.value = 'Books';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();
    expect(fixture.componentInstance.categories().map((category) => category.name)).toEqual(['Books', 'Furniture']);
    expect(element.querySelector('app-product-form select')?.textContent).toContain('Books');
    expect(input.value).toBe('');
  });

  it('prevents product saves when categories fail to load and supports retry', async () => {
    const getCategories = vi.fn()
      .mockReturnValueOnce(throwError(() => new Error('unavailable')))
      .mockReturnValue(of([{ id: 8, name: 'Furniture' }]));
    const fixture = await renderAs(true, undefined, getCategories);
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Could not load categories.');
    const productButton = element.querySelector<HTMLButtonElement>('app-product-form button[type=submit]')!;
    expect(productButton.disabled).toBe(true);
    fixture.componentInstance.loadCategories();
    fixture.detectChanges();
    expect(fixture.componentInstance.categories()[0].name).toBe('Furniture');
    expect(fixture.componentInstance.categoriesError()).toBeNull();
  });

  it('applies filters, resets pagination, and ignores stale responses', async () => {
    const pending: Subject<ProductSearchPage>[] = [];
    const searchProducts = vi.fn((_filters: ProductSearchFilters) => {
      const request = new Subject<ProductSearchPage>();
      pending.push(request);
      return request;
    });
    const fixture = await renderAs(false, searchProducts);
    const component = fixture.componentInstance;
    pending[0].next({ products: [product], page: 0, size: 20, totalElements: 25, totalPages: 2 });
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    const next = element.querySelectorAll<HTMLButtonElement>('nav button')[1];
    next.click();
    expect(searchProducts.mock.calls[1][0].page).toBe(1);
    const inputs = element.querySelectorAll<HTMLInputElement>('form input');
    inputs[0].value = ' mouse ';
    inputs[1].value = '5';
    inputs[2].value = '20';
    inputs[3].checked = true;
    const selects = element.querySelectorAll<HTMLSelectElement>('form select');
    selects[0].value = '8';
    selects[1].value = 'price_desc';
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(
      new Event('submit', { bubbles: true, cancelable: true }),
    );
    expect(searchProducts.mock.calls[2][0]).toEqual({
      q: 'mouse', minPrice: 5, maxPrice: 20, inStock: true,
      sort: 'price_desc', categoryId: 8, page: 0, size: 20,
    });
    pending[1].next({ products: [product], page: 1, size: 20, totalElements: 25, totalPages: 2 });
    expect(component.loading()).toBe(true);
    pending[2].next({ products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    fixture.detectChanges();
    expect(component.page()).toBe(0);
    expect(fixture.nativeElement.textContent).toContain('No products found.');

    component.applyFilters('', '30', '10', false, 'name_asc', '');
    expect(searchProducts).toHaveBeenCalledTimes(3);
    expect(component.errorMessage()).toContain('valid price range');
  });

  it('returns to the last available page when the current page becomes empty', async () => {
    const searchProducts = vi.fn((filters: ProductSearchFilters) => of(
      filters.page === 0
        ? { products: [product], page: 0, size: 20, totalElements: 21, totalPages: 2 }
        : { products: [], page: 1, size: 20, totalElements: 20, totalPages: 1 },
    ));
    const fixture = await renderAs(true, searchProducts);
    fixture.componentInstance.changePage(1);
    expect(searchProducts.mock.calls.map(([filters]) => filters.page)).toEqual([0, 1, 0]);
    expect(fixture.componentInstance.page()).toBe(0);
    expect(fixture.componentInstance.products()).toEqual([product]);
  });
});
