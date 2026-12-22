import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subscription } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { ProductReviewService } from '../services/product-review.service';
import { ProductService } from '../services/product.service';
import { CartService } from '../services/cart.service';
import { WishlistService } from '../services/wishlist.service';
import { Product } from '../models/product.model';
import { ProductReviewsResponse } from '../models/product-review.model';

@Component({
  selector: 'app-product-detail',
  standalone: true,
  imports: [CurrencyPipe, DatePipe, DecimalPipe, RouterLink],
  template: `
    <p><a routerLink="/">Back to products</a></p>
    @if (loading()) {
      <p>Loading product...</p>
    } @else if (errorMessage()) {
      <p role="alert">{{ errorMessage() }}</p>
      @if (productId !== null) {
        <button type="button" (click)="loadProduct(productId)">Retry</button>
      }
    } @else if (product(); as item) {
      <article>
        <h2>{{ item.name }}</h2>
        @if (item.imageUrl && !imageFailed()) {
          <img [src]="item.imageUrl" [alt]="item.name" (error)="imageFailed.set(true)"
            style="max-width:100%; max-height:400px;" />
        } @else {
          <p>No product image available.</p>
        }
        <p>SKU: {{ item.sku }}</p>
        @if (item.category; as category) {
          <p>Category: {{ category.name }}</p>
        }
        <p style="white-space:pre-line;">{{ item.description || 'No description available.' }}</p>
        <p><strong>{{ item.price | currency }}</strong></p>
        <p>{{ item.stockQuantity > 0 ? 'In stock (' + item.stockQuantity + ')' : 'Out of stock' }}</p>
        <p>Rating: {{ item.averageRating | number:'1.1-1' }} / 5 ({{ item.reviewCount }} reviews)</p>
        <button type="button"
          [disabled]="item.stockQuantity <= 0 || cart.loading() || cart.syncing() || cart.updating()"
          (click)="cart.addProduct(item)">Add to Cart</button>
        @if (auth.isAuthenticated()) {
          <button type="button" [disabled]="wishlist.loading() || wishlistPending()"
            (click)="toggleWishlist(item.id)">
            {{ wishlist.isSaved(item.id) ? 'Remove from wishlist' : 'Save to wishlist' }}
          </button>
        } @else {
          <a routerLink="/login">Sign in to save to wishlist</a>
        }
        @if (wishlist.errorMessage()) {
          <p role="alert">{{ wishlist.errorMessage() }}</p>
        }
      </article>
      <section aria-label="Product reviews">
        <h3>Customer reviews</h3>
        @if (reviewsLoading()) {
          <p>Loading reviews...</p>
        } @else if (reviewsError()) {
          <p role="alert">{{ reviewsError() }}</p>
          <button type="button" (click)="loadReviews(item.id)">Retry reviews</button>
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
      </section>
    }
  `,
})
export class ProductDetailComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly productService = inject(ProductService);
  private readonly reviewService = inject(ProductReviewService);
  readonly cart = inject(CartService);
  readonly wishlist = inject(WishlistService);
  readonly auth = inject(AuthService);

  readonly product = signal<Product | null>(null);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly imageFailed = signal(false);
  readonly reviewPage = signal<ProductReviewsResponse | null>(null);
  readonly reviewsLoading = signal(false);
  readonly reviewsError = signal<string | null>(null);
  readonly wishlistPending = signal(false);
  productId: number | null = null;
  private routeSubscription: Subscription | null = null;
  private productSubscription: Subscription | null = null;
  private reviewSubscription: Subscription | null = null;

  ngOnInit(): void {
    this.routeSubscription = this.route.paramMap.subscribe((params) => {
      const rawId = params.get('id') ?? '';
      const id = Number(rawId);
      if (!/^[1-9]\d*$/.test(rawId) || !Number.isSafeInteger(id)) {
        this.productSubscription?.unsubscribe();
        this.reviewSubscription?.unsubscribe();
        this.productId = null;
        this.product.set(null);
        this.loading.set(false);
        this.errorMessage.set('Invalid product.');
        return;
      }
      this.loadProduct(id);
    });
  }

  ngOnDestroy(): void {
    this.routeSubscription?.unsubscribe();
    this.productSubscription?.unsubscribe();
    this.reviewSubscription?.unsubscribe();
  }

  loadProduct(id: number): void {
    this.productSubscription?.unsubscribe();
    this.reviewSubscription?.unsubscribe();
    this.productId = id;
    this.product.set(null);
    this.reviewPage.set(null);
    this.errorMessage.set(null);
    this.imageFailed.set(false);
    this.loading.set(true);
    this.productSubscription = this.productService.getProduct(id).subscribe({
      next: (product) => {
        this.product.set(product);
        this.loading.set(false);
        this.loadReviews(id);
      },
      error: (error) => {
        this.loading.set(false);
        this.errorMessage.set(error.status === 404 ? 'Product not found.' : 'Could not load product.');
      },
    });
  }

  loadReviews(id: number): void {
    this.reviewSubscription?.unsubscribe();
    this.reviewsLoading.set(true);
    this.reviewsError.set(null);
    this.reviewSubscription = this.reviewService.getProductReviews(id).subscribe({
      next: (page) => {
        this.reviewPage.set(page);
        this.reviewsLoading.set(false);
      },
      error: () => {
        this.reviewsError.set('Could not load product reviews.');
        this.reviewsLoading.set(false);
      },
    });
  }

  toggleWishlist(productId: number): void {
    this.wishlistPending.set(true);
    const request: Observable<unknown> = this.wishlist.isSaved(productId)
      ? this.wishlist.removeProduct(productId)
      : this.wishlist.addProduct(productId);
    request.subscribe({
      next: () => this.wishlistPending.set(false),
      error: () => this.wishlistPending.set(false),
    });
  }
}
