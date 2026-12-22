import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, Subject } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product, ProductSearchFilters, ProductSearchPage } from '../models/product.model';
import { CartService } from '../services/cart.service';
import { ProductService } from '../services/product.service';
import { ProductReviewService } from '../services/product-review.service';
import { WishlistService } from '../services/wishlist.service';
import { CatalogTableComponent } from './catalog-table.component';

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
  };

  async function renderAs(
    isAdmin: boolean,
    searchProducts: (filters: ProductSearchFilters) => Observable<ProductSearchPage> =
      () => of({ products: [product], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
  ) {
    await TestBed.configureTestingModule({
      imports: [CatalogTableComponent],
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: { isAdmin: () => isAdmin, isAuthenticated: () => false },
        },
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
    element.querySelector<HTMLSelectElement>('form select')!.value = 'price_desc';
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(
      new Event('submit', { bubbles: true, cancelable: true }),
    );
    expect(searchProducts.mock.calls[2][0]).toEqual({
      q: 'mouse', minPrice: 5, maxPrice: 20, inStock: true,
      sort: 'price_desc', page: 0, size: 20,
    });
    pending[1].next({ products: [product], page: 1, size: 20, totalElements: 25, totalPages: 2 });
    expect(component.loading()).toBe(true);
    pending[2].next({ products: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    fixture.detectChanges();
    expect(component.page()).toBe(0);
    expect(fixture.nativeElement.textContent).toContain('No products found.');

    component.applyFilters('', '30', '10', false, 'name_asc');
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
