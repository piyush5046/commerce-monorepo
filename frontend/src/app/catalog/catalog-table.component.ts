import { DatePipe, DecimalPipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { Product, ProductRequest, ProductSearchFilters } from '../models/product.model';
import { ProductReviewsResponse } from '../models/product-review.model';
import { CartService } from '../services/cart.service';
import { ProductService } from '../services/product.service';
import { ProductReviewService } from '../services/product-review.service';
import { WishlistService } from '../services/wishlist.service';
import { ProductFormComponent } from './product-form.component';
import { Category } from '../models/category.model';
import { CategoryService } from '../services/category.service';
import { ProductComparisonService } from './product-comparison.service';
import { RecommendationsComponent } from './recommendations.component';

@Component({
  selector: 'app-catalog-table',
  standalone: true,
  imports: [MoneyPipe, DatePipe, DecimalPipe, ProductFormComponent, RouterLink, RecommendationsComponent],
  template: `
    <h2>Products</h2>
    <app-recommendations mode="personalized" />

    @if (auth.isAdmin()) {
      <form (submit)="$event.preventDefault(); createCategory(categoryName)">
        <label>
          New category
          <input #categoryName type="text" maxlength="100" required [disabled]="categoryCreating()" />
        </label>
        <button type="submit" [disabled]="categoriesLoading() || !!categoriesError() || categoryCreating()">Add category</button>
      </form>
      @if (categoryCreateError()) {
        <p role="alert">{{ categoryCreateError() }}</p>
      }
      <app-product-form
        [editingProduct]="editingProduct()"
        [categories]="categories()"
        [categoriesUnavailable]="categoriesLoading() || !!categoriesError()"
        (save)="onSave($event)"
        (cancelEdit)="editingProduct.set(null)"
      />
    }

    @if (categoriesLoading()) {
      <p>Loading categories...</p>
    } @else if (categoriesError()) {
      <p role="alert">{{ categoriesError() }}</p>
      <button type="button" (click)="loadCategories()">Retry categories</button>
    }

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }
    @if (wishlist.errorMessage()) {
      <p role="alert" style="color:#b91c1c;">{{ wishlist.errorMessage() }}</p>
    }
    @if (comparison.error()) { <p role="alert">{{ comparison.error() }}</p> }

    <form (submit)="$event.preventDefault(); applyFilters(search.value, minPrice.value, maxPrice.value, inStock.checked, sort.value, categoryFilter.value)">
      <label>
        Search name or SKU
        <input #search type="search" maxlength="100" />
      </label>
      <label>
        Minimum price
        <input #minPrice type="number" min="0" step="0.01" />
      </label>
      <label>
        Maximum price
        <input #maxPrice type="number" min="0" step="0.01" />
      </label>
      <label><input #inStock type="checkbox" /> In stock only</label>
      <label>
        Category
        <select #categoryFilter [disabled]="categoriesLoading() || !!categoriesError()">
          <option value="">All categories</option>
          @for (category of categories(); track category.id) {
            <option [value]="category.id">{{ category.name }}</option>
          }
        </select>
      </label>
      <label>
        Sort by
        <select #sort>
          <option value="name_asc">Name: A to Z</option>
          <option value="name_desc">Name: Z to A</option>
          <option value="price_asc">Default price: low to high</option>
          <option value="price_desc">Default price: high to low</option>
        </select>
      </label>
      <button type="submit">Search</button>
    </form>

    @if (loading()) {
      <p>Loading products...</p>
    } @else if (loadFailed()) {
      <button type="button" (click)="loadProducts()">Retry loading products</button>
    } @else {
    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>SKU</th>
          <th>Name</th>
          <th>Price</th>
          <th>Rating</th>
          <th>Stock</th>
          <th>Actions</th>
        </tr>
      </thead>
      <tbody>
        @for (product of products(); track product.id) {
          <tr>
            <td>{{ product.sku }}</td>
            <td><a [routerLink]="['/products', product.id]">{{ product.name }}</a></td>
            <td>{{ product.price | money }} @if (product.hasVariants) { (default option) }</td>
            <td>
              <strong>{{ product.averageRating | number:'1.1-1' }} / 5</strong>
              <span> ({{ product.reviewCount }})</span>
              @if (product.reviewCount > 0) {
                <button type="button" (click)="toggleReviews(product.id)">
                  {{ activeReviewProductId() === product.id ? 'Hide reviews' : 'Read reviews' }}
                </button>
                @if (activeReviewProductId() === product.id) {
                  @if (reviewsError()) {
                    <p role="alert">{{ reviewsError() }}</p>
                  } @else if (reviewsLoading()) {
                    <p>Loading reviews...</p>
                  } @else if (reviewPage(); as page) {
                    @for (review of page.reviews; track review.id) {
                      <p>
                        <strong>{{ review.rating }} / 5</strong>
                        @if (review.verifiedPurchase) { · Verified purchase }
                        <br />{{ review.reviewText }}
                        <br /><small>{{ review.createdAt | date:'mediumDate' }}</small>
                      </p>
                    } @empty {
                      <p>No approved reviews yet.</p>
                    }
                    @if (page.totalReviews > page.reviews.length) {
                      <small>Showing {{ page.reviews.length }} of {{ page.totalReviews }} reviews.</small>
                    }
                  }
                }
              }
            </td>
            <td>{{ product.totalStock ?? product.stockQuantity }}</td>
            <td style="display:flex; gap:6px;">
              @if (product.hasVariants) {
                <a [routerLink]="['/products', product.id]">Choose options</a>
              } @else {
              <button
                type="button"
                [disabled]="
                  product.stockQuantity <= 0 || cart.loading() || cart.syncing() || cart.updating()
                "
                (click)="cart.addProduct(product)"
              >
                Add to Cart
              </button>
              }
              @if (auth.isAuthenticated()) {
                <button
                  type="button"
                  [disabled]="wishlist.loading() || wishlistActionId() === product.id"
                  (click)="toggleWishlist(product.id)"
                >
                  {{ wishlist.isSaved(product.id) ? 'Remove Wishlist' : 'Save to Wishlist' }}
                </button>
                @if ((product.totalStock ?? product.stockQuantity) === 0) {
                  <button
                    type="button"
                    [disabled]="wishlist.loading() || wishlistActionId() === product.id"
                    (click)="toggleStockAlert(product.id)"
                  >
                    {{
                      wishlistActionId() === product.id
                        ? 'Saving...'
                        : wishlist.isSubscribed(product.id)
                          ? 'Cancel stock alert'
                          : 'Notify me'
                    }}
                  </button>
                }
              } @else if ((product.totalStock ?? product.stockQuantity) === 0) {
                <a routerLink="/login">Sign in for a restock alert</a>
              }
              <button type="button" (click)="comparison.toggle(product)">
                {{ comparison.contains(product.id) ? 'Remove comparison' : 'Compare' }}
              </button>
              @if (auth.isAdmin()) {
                <button type="button" (click)="editingProduct.set(product)">Edit</button>
                <button type="button" (click)="onDelete(product.id)">Delete</button>
              }
            </td>
          </tr>
        } @empty {
          <tr>
            <td colspan="6">No products found.</td>
          </tr>
        }
      </tbody>
    </table>
    @if (totalPages() > 0) {
      <nav aria-label="Product pages">
        <button type="button" [disabled]="page() === 0" (click)="changePage(page() - 1)">Previous</button>
        <span> Page {{ page() + 1 }} of {{ totalPages() }} ({{ totalElements() }} products) </span>
        <button type="button" [disabled]="page() + 1 >= totalPages()" (click)="changePage(page() + 1)">Next</button>
      </nav>
    }
    }
  `,
})
export class CatalogTableComponent implements OnInit, OnDestroy {
  private readonly productService = inject(ProductService);
  private readonly categoryService = inject(CategoryService);
  readonly cart = inject(CartService);
  readonly auth = inject(AuthService);
  readonly wishlist = inject(WishlistService);
  readonly comparison = inject(ProductComparisonService);

  readonly products = signal<Product[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly categoriesLoading = signal(true);
  readonly categoriesError = signal<string | null>(null);
  readonly categoryCreating = signal(false);
  readonly categoryCreateError = signal<string | null>(null);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly totalElements = signal(0);
  readonly editingProduct = signal<Product | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly activeReviewProductId = signal<number | null>(null);
  readonly reviewPage = signal<ProductReviewsResponse | null>(null);
  readonly reviewsLoading = signal(false);
  readonly reviewsError = signal<string | null>(null);
  readonly wishlistActionId = signal<number | null>(null);
  private readonly productReviewService = inject(ProductReviewService);
  private searchSubscription: Subscription | null = null;
  private filters: ProductSearchFilters = { q: '', inStock: false, sort: 'name_asc', page: 0, size: 20 };

  ngOnInit(): void {
    this.loadCategories();
    this.loadProducts();
  }

  ngOnDestroy(): void {
    this.searchSubscription?.unsubscribe();
  }

  applyFilters(q: string, min: string, max: string, inStock: boolean, sort: string, category: string): void {
    const minPrice = min === '' ? undefined : Number(min);
    const maxPrice = max === '' ? undefined : Number(max);
    if ((minPrice !== undefined && (!Number.isFinite(minPrice) || minPrice < 0))
      || (maxPrice !== undefined && (!Number.isFinite(maxPrice) || maxPrice < 0))
      || (minPrice !== undefined && maxPrice !== undefined && minPrice > maxPrice)) {
      this.errorMessage.set('Enter a valid price range.');
      return;
    }
    if (sort !== 'name_asc' && sort !== 'name_desc' && sort !== 'price_asc' && sort !== 'price_desc') {
      this.errorMessage.set('Choose a valid sort order.');
      return;
    }
    const categoryId = category ? Number(category) : undefined;
    if (categoryId !== undefined && (!Number.isSafeInteger(categoryId) || categoryId <= 0)) {
      this.errorMessage.set('Choose a valid category.');
      return;
    }
    this.filters = { ...this.filters, q: q.trim(), minPrice, maxPrice, inStock, sort, categoryId, page: 0 };
    this.loadProducts();
  }

  loadCategories(): void {
    this.categoriesLoading.set(true);
    this.categoriesError.set(null);
    this.categoryService.getCategories().subscribe({
      next: (categories) => {
        this.categories.set(categories);
        this.categoriesLoading.set(false);
      },
      error: () => {
        this.categoriesError.set('Could not load categories.');
        this.categoriesLoading.set(false);
      },
    });
  }

  createCategory(input: HTMLInputElement): void {
    const name = input.value.trim();
    if (!name) {
      this.categoryCreateError.set('Enter a category name.');
      return;
    }
    if (this.categoriesLoading() || this.categoriesError() || this.categoryCreating()) return;
    this.categoryCreating.set(true);
    this.categoryCreateError.set(null);
    this.categoryService.createCategory(name).subscribe({
      next: (category) => {
        this.categories.update((items) => [...items, category].sort((a, b) => a.name.localeCompare(b.name)));
        input.value = '';
        this.categoryCreating.set(false);
      },
      error: (error) => {
        this.categoryCreateError.set(error.status === 409
          ? 'A category with this name already exists.'
          : error.error?.message ?? 'Could not create category.');
        this.categoryCreating.set(false);
      },
    });
  }

  changePage(page: number): void {
    if (page < 0 || page >= this.totalPages()) return;
    this.filters = { ...this.filters, page };
    this.loadProducts();
  }

  loadProducts(): void {
    this.searchSubscription?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.errorMessage.set(null);
    this.activeReviewProductId.set(null);
    this.reviewPage.set(null);
    this.searchSubscription = this.productService.searchProducts(this.filters).subscribe({
      next: (result) => {
        if (result.products.length === 0 && result.page > 0) {
          this.filters = { ...this.filters, page: Math.max(0, result.totalPages - 1) };
          this.loadProducts();
          return;
        }
        this.products.set(result.products);
        this.page.set(result.page);
        this.totalPages.set(result.totalPages);
        this.totalElements.set(result.totalElements);
        this.loading.set(false);
        this.errorMessage.set(null);
      },
      error: () => {
        this.products.set([]);
        this.totalPages.set(0);
        this.totalElements.set(0);
        this.loading.set(false);
        this.loadFailed.set(true);
        this.errorMessage.set('Failed to load products.');
      },
    });
  }

  onSave(payload: ProductRequest): void {
    const editing = this.editingProduct();
    const request$ = editing
      ? this.productService.updateProduct(editing.id, payload)
      : this.productService.createProduct(payload);

    request$.subscribe({
      next: () => {
        this.editingProduct.set(null);
        this.loadProducts();
      },
      error: (err) => {
        this.errorMessage.set(
          err?.error?.message ?? 'Save failed (check duplicate SKU or fields).',
        );
      },
    });
  }

  onDelete(id: number): void {
    this.productService.deleteProduct(id).subscribe({
      next: () => {
        if (this.editingProduct()?.id === id) {
          this.editingProduct.set(null);
        }
        this.loadProducts();
      },
      error: () => this.errorMessage.set('Failed to delete product.'),
    });
  }

  toggleWishlist(productId: number): void {
    this.wishlistActionId.set(productId);
    if (this.wishlist.isSaved(productId)) {
      this.wishlist.removeProduct(productId).subscribe({
        next: () => this.wishlistActionId.set(null),
        error: () => this.wishlistActionId.set(null),
      });
    } else {
      this.wishlist.addProduct(productId).subscribe({
        next: () => this.wishlistActionId.set(null),
        error: () => this.wishlistActionId.set(null),
      });
    }
  }

  toggleStockAlert(productId: number): void {
    this.wishlistActionId.set(productId);
    this.wishlist
      .setStockAlert(productId, !this.wishlist.isSubscribed(productId))
      .subscribe({
        next: () => this.wishlistActionId.set(null),
        error: () => this.wishlistActionId.set(null),
      });
  }

  toggleReviews(productId: number): void {
    if (this.activeReviewProductId() === productId) {
      this.activeReviewProductId.set(null);
      this.reviewPage.set(null);
      this.reviewsError.set(null);
      return;
    }

    this.activeReviewProductId.set(productId);
    this.reviewPage.set(null);
    this.reviewsError.set(null);
    this.reviewsLoading.set(true);
    this.productReviewService.getProductReviews(productId).subscribe({
      next: (page) => {
        if (this.activeReviewProductId() === productId) {
          this.reviewPage.set(page);
          this.reviewsLoading.set(false);
        }
      },
      error: () => {
        if (this.activeReviewProductId() === productId) {
          this.reviewsError.set('Could not load product reviews.');
          this.reviewsLoading.set(false);
        }
      },
    });
  }
}
