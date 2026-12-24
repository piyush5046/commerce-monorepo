import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { WishlistService } from '../services/wishlist.service';
import { SharedWishlistItem } from '../models/wishlist.model';

const RESERVATION_STORAGE_KEY = 'commerce_gift_reservation_v1_';

@Component({
  selector: 'app-shared-wishlist',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <p><a routerLink="/">Back to store</a></p>
    <h2>Shared wishlist</h2>
    <p>
      Reserve an unclaimed item to avoid duplicate gifts. Reservations do not change inventory,
      and the buyer's identity stays private.
    </p>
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
            @if (item.giftReserved) {
              <p>Reserved — buyer identity is private.</p>
              @if (reservationTokens()[item.productId]) {
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="cancelReservation(item)"
                >
                  {{ pendingProductId() === item.productId ? 'Saving...' : 'Cancel my reservation' }}
                </button>
              }
            } @else {
              <button
                type="button"
                [disabled]="pendingProductId() === item.productId"
                (click)="reserveGift(item)"
              >
                {{ pendingProductId() === item.productId ? 'Saving...' : 'Reserve this gift' }}
              </button>
            }
            @if (!item.giftReserved || reservationTokens()[item.productId]) {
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
  private readonly destroyRef = inject(DestroyRef);
  private readonly wishlist = inject(WishlistService);
  readonly cart = inject(CartService);
  readonly items = signal<SharedWishlistItem[]>([]);
  readonly loading = signal(true);
  readonly errorMessage = signal<string | null>(null);
  readonly pendingProductId = signal<number | null>(null);
  readonly reservationTokens = signal<Record<number, string>>({});
  private currentShareToken: string | null = null;
  private loadGeneration = 0;

  ngOnInit(): void {
    this.route.paramMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => this.loadWishlist(params.get('token')));
  }

  loadWishlist(token = this.route.snapshot.paramMap.get('token')): void {
    const generation = ++this.loadGeneration;
    this.currentShareToken = token;
    this.pendingProductId.set(null);
    this.reservationTokens.set({});
    if (!token) {
      this.errorMessage.set('This wishlist link is invalid or has been revoked.');
      this.loading.set(false);
      this.items.set([]);
      return;
    }
    this.loading.set(true);
    this.errorMessage.set(null);
    this.wishlist.getSharedWishlist(token).subscribe({
      next: (response) => {
        if (generation !== this.loadGeneration) return;
        this.items.set(response.items);
        const reservationTokens: Record<number, string> = {};
        for (const item of response.items) {
          const reservationToken = sessionStorage.getItem(
            this.reservationStorageKey(token, item.productId),
          );
          if (reservationToken) reservationTokens[item.productId] = reservationToken;
        }
        this.reservationTokens.set(reservationTokens);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        if (generation !== this.loadGeneration) return;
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

  reserveGift(item: SharedWishlistItem): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    this.pendingProductId.set(item.productId);
    this.wishlist.reserveGift(shareToken, item.productId).subscribe({
      next: ({ token }) => {
        sessionStorage.setItem(this.reservationStorageKey(shareToken, item.productId), token);
        if (this.currentShareToken !== shareToken) return;
        this.reservationTokens.update((tokens) => ({ ...tokens, [item.productId]: token }));
        this.pendingProductId.set(null);
        this.loadWishlist();
      },
      error: (error: unknown) => {
        if (this.currentShareToken !== shareToken) return;
        this.pendingProductId.set(null);
        if (this.errorStatus(error) === 409) {
          this.loadWishlist();
        } else {
          this.errorMessage.set('Could not reserve this gift. Please try again.');
        }
      },
    });
  }

  cancelReservation(item: SharedWishlistItem): void {
    const shareToken = this.currentShareToken;
    const token = this.reservationTokens()[item.productId];
    if (!shareToken || !token) return;
    this.pendingProductId.set(item.productId);
    this.wishlist.cancelGiftReservation(token).subscribe({
      next: () => {
        sessionStorage.removeItem(this.reservationStorageKey(shareToken, item.productId));
        if (this.currentShareToken !== shareToken) return;
        this.reservationTokens.update((tokens) => {
          const next = { ...tokens };
          delete next[item.productId];
          return next;
        });
        this.pendingProductId.set(null);
        this.loadWishlist();
      },
      error: () => {
        if (this.currentShareToken !== shareToken) return;
        this.pendingProductId.set(null);
        this.errorMessage.set('Could not cancel this reservation. Please try again.');
      },
    });
  }

  private reservationStorageKey(shareToken: string, productId: number): string {
    return `${RESERVATION_STORAGE_KEY}${shareToken}_${productId}`;
  }

  private errorStatus(error: unknown): number | null {
    return typeof error === 'object' &&
      error !== null &&
      'status' in error &&
      typeof error.status === 'number'
      ? error.status
      : null;
  }
}
