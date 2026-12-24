import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { WishlistService } from '../services/wishlist.service';
import { SharedWishlistItem } from '../models/wishlist.model';

@Component({
  selector: 'app-shared-wishlist',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <p><a routerLink="/">Back to store</a></p>
    <h2>Shared wishlist</h2>
    <p>This read-only list shows current product details. The owner's account information is private.</p>
    @if (loading()) {
      <p>Loading wishlist...</p>
    } @else if (errorMessage()) {
      <p role="alert">{{ errorMessage() }}</p>
      <button type="button" (click)="loadWishlist()">Retry</button>
    } @else {
      <ul>
        @for (item of items(); track item.productId) {
          <li>
            @if (item.imageUrl) {
              <img [src]="item.imageUrl" [alt]="item.name" style="max-width:160px; max-height:160px;" />
            }
            <h3><a [routerLink]="['/products', item.productId]">{{ item.name }}</a></h3>
            <p>SKU: {{ item.sku }}</p>
            <p>{{ item.price | money }}</p>
            <p>{{ item.totalStock > 0 ? 'In stock (' + item.totalStock + ')' : 'Out of stock' }}</p>
            @if (item.stockQuantity > 0) {
              <button
                type="button"
                [disabled]="cart.loading() || cart.syncing() || cart.updating()"
                (click)="addToCart(item)"
              >
                Add default option to cart
              </button>
            } @else if (item.hasVariants && item.totalStock > 0) {
              <a [routerLink]="['/products', item.productId]">Choose an available option</a>
            } @else {
              <button type="button" disabled>Out of stock</button>
            }
          </li>
        } @empty {
          <li>This wishlist is currently empty.</li>
        }
      </ul>
    }
  `,
})
export class SharedWishlistComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly wishlist = inject(WishlistService);
  readonly cart = inject(CartService);
  readonly items = signal<SharedWishlistItem[]>([]);
  readonly loading = signal(true);
  readonly errorMessage = signal<string | null>(null);

  ngOnInit(): void {
    this.loadWishlist();
  }

  loadWishlist(): void {
    const token = this.route.snapshot.paramMap.get('token');
    if (!token) {
      this.errorMessage.set('This wishlist link is invalid or has been revoked.');
      this.loading.set(false);
      return;
    }
    this.loading.set(true);
    this.errorMessage.set(null);
    this.wishlist.getSharedWishlist(token).subscribe({
      next: (response) => {
        this.items.set(response.items);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.errorMessage.set(
          this.errorStatus(error) === 404
            ? 'This wishlist link is invalid or has been revoked.'
            : 'Could not load this wishlist. Please try again.',
        );
        this.loading.set(false);
      },
    });
  }

  addToCart(item: SharedWishlistItem): void {
    this.cart.addProduct({
      id: item.productId,
      sku: item.sku,
      name: item.name,
      price: item.price,
      stockQuantity: item.stockQuantity,
    });
  }

  private errorStatus(error: unknown): number | null {
    return typeof error === 'object' && error !== null && 'status' in error
      && typeof error.status === 'number'
      ? error.status
      : null;
  }
}
