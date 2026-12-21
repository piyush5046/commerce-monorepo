import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product } from '../models/product.model';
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
  };

  async function renderAs(isAdmin: boolean): Promise<HTMLElement> {
    await TestBed.configureTestingModule({
      imports: [CatalogTableComponent],
      providers: [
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
        { provide: ProductService, useValue: { getProducts: () => of([product]) } },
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
    return fixture.nativeElement as HTMLElement;
  }

  it('shows product management controls to admins', async () => {
    const element = await renderAs(true);

    expect(element.querySelector('app-product-form')).toBeTruthy();
    expect(element.textContent).toContain('Edit');
    expect(element.textContent).toContain('Delete');
  });

  it('hides product management controls from customers', async () => {
    const element = await renderAs(false);

    expect(element.querySelector('app-product-form')).toBeNull();
    expect(element.textContent).not.toContain('Edit');
    expect(element.textContent).not.toContain('Delete');
    expect(element.textContent).toContain('Add to Cart');
  });
});
