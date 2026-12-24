import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { interval } from 'rxjs';
import { MoneyPipe } from '../services/money.pipe';
import { CartService } from '../services/cart.service';
import { WishlistService } from '../services/wishlist.service';
import {
  SharedWishlistItem,
  WishlistGiftPurchaseToken,
  WishlistGiftReservationToken,
} from '../models/wishlist.model';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';

const RESERVATION_STORAGE_KEY = 'commerce_gift_reservation_v1_';
const PURCHASED_ELSEWHERE_STORAGE_KEY = 'commerce_gift_purchased_elsewhere_v1_';

@Component({
  selector: 'app-shared-wishlist',
  standalone: true,
  imports: [DatePipe, MoneyPipe, RouterLink],
  template: `
    <p><a routerLink="/">Back to store</a></p>
    <h2>Shared wishlist</h2>
    <p>
      Reserve an unclaimed item to avoid duplicate gifts. Reservations do not change inventory,
      and the buyer's identity stays private.
    </p>
    @if (registryClosed()) {
      <p role="status">
        This gift registry is closed. New reservations are disabled, but your existing reservations
        can still be purchased or canceled.
      </p>
    }
    @if (eventName() || eventDate() || eventNote()) {
      <section aria-label="Gift registry event">
        @if (eventName()) {
          <h3>{{ eventName() }}</h3>
        }
        @if (eventDate()) {
          <p>Event date: {{ eventDate() }}</p>
        }
        @if (eventNote()) {
          <p>{{ eventNote() }}</p>
        }
      </section>
    }
    @if (loading()) {
      <p>Loading wishlist...</p>
    } @else if (errorMessage()) {
      <p role="alert">{{ errorMessage() }}</p>
      <button type="button" (click)="loadWishlist()">Retry</button>
    } @else {
      @if (items().length > 0) {
        <section aria-label="Gift registry display options">
          <label>
            Sort gifts
            <select
              #giftSort
              aria-label="Sort registry gifts"
              [value]="sortMode()"
              (change)="setSortMode(giftSort.value)"
            >
              <option value="default">Original order</option>
              <option value="priority">Priority: high to low</option>
            </select>
          </label>
          <label>
            <input
              #remainingGiftToggle
              type="checkbox"
              aria-label="Show only gifts still needed"
              [checked]="remainingOnly()"
              (change)="remainingOnly.set(remainingGiftToggle.checked)"
            />
            Show only gifts still needed
          </label>
          @if (categoryOptions().length > 0) {
            <label>
              Filter by category
              <select
                #giftCategoryFilter
                aria-label="Filter registry by category"
                [value]="categoryFilter()"
                (change)="categoryFilter.set(giftCategoryFilter.value)"
              >
                <option value="">All categories</option>
                @for (category of categoryOptions(); track category) {
                  <option [value]="category">{{ category }}</option>
                }
              </select>
            </label>
          }
        </section>
      }
      @if (items().length > 0) {
        <section aria-label="Gift progress by category">
          <h3>Progress by category</h3>
          @for (category of categoryProgress(); track category.key) {
            <article>
              <h4>{{ category.name }}</h4>
              <progress
                [value]="category.purchased + category.reserved"
                [max]="category.desired"
                [attr.aria-label]="'Purchased or reserved gifts in ' + category.name"
              ></progress>
              <p>
                Purchased {{ category.purchased }}, reserved {{ category.reserved }}, and
                {{ category.remaining }} still needed of {{ category.desired }} desired gifts.
              </p>
            </article>
          }
        </section>
      }
      <ul>
        @for (item of displayedItems(); track item.productId) {
          <li>
            @if (item.imageUrl) {
              <img [src]="item.imageUrl" [alt]="item.name" style="max-width:160px; max-height:160px;" />
            }
            <h3><a [routerLink]="['/products', item.productId]">{{ item.name }}</a></h3>
            <p>SKU: {{ item.sku }}</p>
            @if (item.giftCategory) {
              <p><strong>Category:</strong> {{ item.giftCategory }}</p>
            }
            <p>
              <strong [style.color]="item.priority === 'HIGH' ? '#b91c1c' : null">
                Priority: {{ priorityLabel(item.priority) }}
              </strong>
            </p>
            @if (item.giftNote) {
              <p style="white-space: pre-wrap;"><strong>Gift preference:</strong> {{ item.giftNote }}</p>
            }
            <p>{{ item.price | money }}</p>
            <p>{{ item.totalStock > 0 ? 'In stock (' + item.totalStock + ')' : 'Out of stock' }}</p>
            <p>
              Reserved {{ item.giftReservedQuantity }} · Purchased {{ item.giftPurchasedQuantity }}
              of {{ item.giftDesiredQuantity }};
              {{ item.giftRemainingQuantity }} remaining. Buyer identity is private.
            </p>
            @if ((expiredReservationCounts()[item.productId] ?? 0) > 0) {
              <p role="status">
                {{ expiredReservationCounts()[item.productId] }} of your saved reservations expired
                and have been released.
              </p>
            }
            @for (claim of reservationClaims()[item.productId] ?? []; track claim.token) {
              <div>
                @if (claim.expiresAt) {
                  <p>Reservation expires {{ claim.expiresAt | date:'medium' }}.</p>
                  <button
                    type="button"
                    [disabled]="pendingProductId() === item.productId"
                    (click)="cancelReservation(item, claim)"
                  >
                    {{ pendingProductId() === item.productId
                      ? 'Saving...'
                      : 'Cancel my reservation (' + claim.quantity + ')' }}
                  </button>
                  @if (item.stockQuantity >= claim.quantity) {
                    <button
                      type="button"
                      [disabled]="cart.loading() || cart.syncing() || cart.updating()"
                      (click)="addClaimToCart(item, claim)"
                    >
                      Add reserved gift to cart ({{ claim.quantity }})
                    </button>
                  } @else if (item.hasVariants && item.totalStock >= claim.quantity) {
                    <button
                      type="button"
                      [disabled]="pendingProductId() === item.productId"
                      (click)="chooseOptionToBuy(item, claim)"
                    >
                      Choose an option to buy this gift
                    </button>
                  }
                } @else {
                  <p>Checking this reservation's expiration...</p>
                }
              </div>
            }
            @for (
              purchase of purchasedElsewhereClaims()[item.productId] ?? [];
              track purchase.token
            ) {
              <div>
                <p>You marked {{ purchase.quantity }} as purchased elsewhere.</p>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="cancelGiftPurchasedElsewhere(item, purchase)"
                >
                  Undo purchased-elsewhere report ({{ purchase.quantity }})
                </button>
              </div>
            }
            @if (registryClosed()) {
              <p>New reservations and purchase reports are disabled for this closed registry.</p>
            } @else if (item.giftRemainingQuantity > 0) {
              <label>
                Quantity to reserve
                <input
                  #claimQuantity
                  type="number"
                  min="1"
                  [max]="item.giftRemainingQuantity"
                  [value]="1"
                />
              </label>
              <button
                type="button"
                [disabled]="pendingProductId() === item.productId"
                (click)="reserveGift(item, claimQuantity.valueAsNumber)"
              >
                {{ pendingProductId() === item.productId ? 'Saving...' : 'Reserve selected quantity' }}
              </button>
              <label>
                Quantity purchased elsewhere
                <input
                  #purchasedElsewhereQuantity
                  type="number"
                  min="1"
                  [max]="item.giftRemainingQuantity"
                  [value]="1"
                  aria-label="Quantity purchased elsewhere"
                />
              </label>
              <button
                type="button"
                [disabled]="pendingProductId() === item.productId"
                (click)="markGiftPurchasedElsewhere(
                  item,
                  purchasedElsewhereQuantity.valueAsNumber
                )"
              >
                {{ pendingProductId() === item.productId
                  ? 'Saving...'
                  : 'Mark as purchased elsewhere' }}
              </button>
            } @else {
              <p>All requested gifts are reserved or purchased.</p>
            }
            @if (!item.giftReserved) {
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
          <li>
            {{ items().length === 0 ? 'This wishlist is currently empty.' : 'No gifts match the selected options.' }}
          </li>
        }
      </ul>
    }
  `,
})
export class SharedWishlistComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly wishlist = inject(WishlistService);
  private readonly giftRegistryCheckout = inject(GiftRegistryCheckoutService);
  readonly cart = inject(CartService);
  readonly items = signal<SharedWishlistItem[]>([]);
  readonly sortMode = signal<'default' | 'priority'>('default');
  readonly remainingOnly = signal(false);
  readonly categoryFilter = signal('');
  readonly categoryOptions = computed(() => {
    const categories = new Map<string, string>();
    for (const item of this.items()) {
      const category = item.giftCategory?.trim();
      if (category) {
        const key = category.toLowerCase();
        if (!categories.has(key)) categories.set(key, category);
      }
    }
    return [...categories.values()].sort((first, second) => first.localeCompare(second));
  });
  readonly categoryProgress = computed(() => {
    const groups = new Map<
      string,
      {
        key: string;
        name: string;
        desired: number;
        purchased: number;
        reserved: number;
        remaining: number;
      }
    >();
    for (const item of this.items()) {
      const categoryName = item.giftCategory?.trim() ?? '';
      const key = categoryName ? `category:${categoryName.toLowerCase()}` : 'uncategorized';
      const group = groups.get(key) ?? {
        key,
        name: categoryName || 'Uncategorized',
        desired: 0,
        purchased: 0,
        reserved: 0,
        remaining: 0,
      };
      group.desired += item.giftDesiredQuantity;
      group.purchased += item.giftPurchasedQuantity;
      group.reserved += item.giftReservedQuantity;
      group.remaining += item.giftRemainingQuantity;
      groups.set(key, group);
    }
    return [...groups.values()].sort((first, second) => first.name.localeCompare(second.name));
  });
  readonly displayedItems = computed(() => {
    let displayed = this.items();
    if (this.remainingOnly()) {
      displayed = displayed.filter((item) => item.giftRemainingQuantity > 0);
    }
    const categoryFilter = this.categoryFilter().toLowerCase();
    if (categoryFilter) {
      displayed = displayed.filter(
        (item) => item.giftCategory?.trim().toLowerCase() === categoryFilter,
      );
    }
    if (this.sortMode() === 'priority') {
      const priorityOrder: Record<SharedWishlistItem['priority'], number> = {
        HIGH: 0,
        NORMAL: 1,
        LOW: 2,
      };
      return [...displayed].sort((first, second) =>
        priorityOrder[first.priority] - priorityOrder[second.priority],
      );
    }
    return displayed;
  });
  readonly loading = signal(true);
  readonly errorMessage = signal<string | null>(null);
  readonly pendingProductId = signal<number | null>(null);
  readonly reservationClaims = signal<Record<number, WishlistGiftReservationToken[]>>({});
  readonly purchasedElsewhereClaims = signal<Record<number, WishlistGiftPurchaseToken[]>>({});
  readonly expiredReservationCounts = signal<Record<number, number>>({});
  readonly eventName = signal<string | null>(null);
  readonly eventDate = signal<string | null>(null);
  readonly eventNote = signal<string | null>(null);
  readonly registryClosed = signal(false);
  private currentShareToken: string | null = null;
  private loadGeneration = 0;

  ngOnInit(): void {
    this.route.paramMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => this.loadWishlist(params.get('token')));
    interval(15_000)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.pruneExpiredReservationClaims());
  }

  loadWishlist(token = this.route.snapshot.paramMap.get('token')): void {
    const generation = ++this.loadGeneration;
    if (token !== this.currentShareToken) {
      this.expiredReservationCounts.set({});
      this.categoryFilter.set('');
    }
    this.currentShareToken = token;
    this.pendingProductId.set(null);
    this.reservationClaims.set({});
    this.purchasedElsewhereClaims.set({});
    this.eventName.set(null);
    this.eventDate.set(null);
    this.eventNote.set(null);
    this.registryClosed.set(false);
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
        this.eventName.set(response.eventName);
        this.eventDate.set(response.eventDate);
        this.eventNote.set(response.eventNote);
        this.registryClosed.set(response.closed);
        const reservationClaims: Record<number, WishlistGiftReservationToken[]> = {};
        const purchasedElsewhereClaims: Record<number, WishlistGiftPurchaseToken[]> = {};
        for (const item of response.items) {
          const claims = this.readReservationClaims(token, item.productId);
          if (claims.length) reservationClaims[item.productId] = claims;
          const purchases = this.readPurchasedElsewhereClaims(token, item.productId);
          if (purchases.length) purchasedElsewhereClaims[item.productId] = purchases;
        }
        this.reservationClaims.set(reservationClaims);
        this.purchasedElsewhereClaims.set(purchasedElsewhereClaims);
        this.loading.set(false);
        this.pruneExpiredReservationClaims();
        this.resolveLegacyReservationExpirations(token, response.items, generation);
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

  addClaimToCart(item: SharedWishlistItem, claim: WishlistGiftReservationToken): void {
    this.errorMessage.set(null);
    this.cart.addProduct({
      id: item.productId,
      sku: item.sku,
      name: item.name,
      price: item.price,
      stockQuantity: item.stockQuantity,
    }, claim.quantity);
    this.giftRegistryCheckout.queueClaim(claim.token, item.productId, claim.quantity);
  }

  chooseOptionToBuy(item: SharedWishlistItem, claim: WishlistGiftReservationToken): void {
    this.pendingProductId.set(item.productId);
    this.giftRegistryCheckout.stageClaim(item.productId, claim);
    void this.router.navigate(['/products', item.productId]).then((navigated) => {
      if (!navigated) {
        this.pendingProductId.set(null);
        this.errorMessage.set('Could not open product options. Please try again.');
      }
    }).catch(() => {
      this.pendingProductId.set(null);
      this.errorMessage.set('Could not open product options. Please try again.');
    });
  }

  reserveGift(item: SharedWishlistItem, quantity: number): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    if (!Number.isSafeInteger(quantity) || quantity < 1) {
      this.errorMessage.set('Enter a whole number of gifts to reserve.');
      return;
    }
    if (quantity > item.giftRemainingQuantity) {
      this.errorMessage.set('That quantity is no longer available. Refresh the wishlist and try again.');
      return;
    }
    this.pendingProductId.set(item.productId);
    this.wishlist.reserveGift(shareToken, item.productId, quantity).subscribe({
      next: (claim) => {
        sessionStorage.setItem(
          this.reservationStorageKey(shareToken, item.productId, claim.token),
          JSON.stringify({ quantity: claim.quantity, expiresAt: claim.expiresAt }),
        );
        if (this.currentShareToken !== shareToken) return;
        this.reservationClaims.update((claims) => ({
          ...claims,
          [item.productId]: [...(claims[item.productId] ?? []), claim],
        }));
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

  markGiftPurchasedElsewhere(item: SharedWishlistItem, quantity: number): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    if (!Number.isSafeInteger(quantity) || quantity < 1) {
      this.errorMessage.set('Enter a whole number of gifts purchased elsewhere.');
      return;
    }
    if (quantity > item.giftRemainingQuantity) {
      this.errorMessage.set('That quantity is no longer available. Refresh the wishlist and try again.');
      return;
    }
    this.errorMessage.set(null);
    this.pendingProductId.set(item.productId);
    this.wishlist.markGiftPurchasedElsewhere(shareToken, item.productId, quantity).subscribe({
      next: (purchase) => {
        sessionStorage.setItem(
          this.purchasedElsewhereStorageKey(shareToken, item.productId, purchase.token),
          String(purchase.quantity),
        );
        if (this.currentShareToken !== shareToken) return;
        this.purchasedElsewhereClaims.update((claims) => ({
          ...claims,
          [item.productId]: [...(claims[item.productId] ?? []), purchase],
        }));
        this.pendingProductId.set(null);
        this.loadWishlist();
      },
      error: (error: unknown) => {
        if (this.currentShareToken !== shareToken) return;
        this.pendingProductId.set(null);
        if (this.errorStatus(error) === 409) {
          this.loadWishlist();
        } else {
          this.errorMessage.set('Could not update this gift as purchased elsewhere. Please try again.');
        }
      },
    });
  }

  priorityLabel(priority: SharedWishlistItem['priority']): string {
    if (priority === 'HIGH') return 'High';
    if (priority === 'LOW') return 'Low';
    return 'Normal';
  }

  setSortMode(value: string): void {
    if (value === 'default' || value === 'priority') this.sortMode.set(value);
  }

  cancelReservation(item: SharedWishlistItem, claim: WishlistGiftReservationToken): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    this.pendingProductId.set(item.productId);
    this.wishlist.cancelGiftReservation(claim.token).subscribe({
      next: () => {
        sessionStorage.removeItem(
          this.reservationStorageKey(shareToken, item.productId, claim.token),
        );
        this.giftRegistryCheckout.removeClaim(claim.token);
        if (this.currentShareToken !== shareToken) return;
        this.reservationClaims.update((claims) => ({
          ...claims,
          [item.productId]: (claims[item.productId] ?? [])
            .filter((storedClaim) => storedClaim.token !== claim.token),
        }));
        this.pendingProductId.set(null);
        this.loadWishlist();
      },
      error: (error: unknown) => {
        if (this.currentShareToken !== shareToken) return;
        this.pendingProductId.set(null);
        if (this.errorStatus(error) === 404) {
          sessionStorage.removeItem(
            this.reservationStorageKey(shareToken, item.productId, claim.token),
          );
          this.reservationClaims.update((claims) => ({
            ...claims,
            [item.productId]: (claims[item.productId] ?? [])
              .filter((storedClaim) => storedClaim.token !== claim.token),
          }));
          this.loadWishlist();
        } else {
          this.errorMessage.set(
            this.errorStatus(error) === 409
              ? 'This reservation is attached to an order or already purchased and can no longer be canceled.'
              : 'Could not cancel this reservation. Please try again.',
          );
        }
      },
    });
  }

  cancelGiftPurchasedElsewhere(item: SharedWishlistItem, purchase: WishlistGiftPurchaseToken): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    this.pendingProductId.set(item.productId);
    this.wishlist.cancelGiftPurchasedElsewhere(purchase.token).subscribe({
      next: () => {
        sessionStorage.removeItem(
          this.purchasedElsewhereStorageKey(shareToken, item.productId, purchase.token),
        );
        if (this.currentShareToken !== shareToken) return;
        this.removePurchasedElsewhereClaimFromState(item.productId, purchase.token);
        this.pendingProductId.set(null);
        this.loadWishlist();
      },
      error: (error: unknown) => {
        if (this.currentShareToken !== shareToken) return;
        this.pendingProductId.set(null);
        if (this.errorStatus(error) === 404) {
          sessionStorage.removeItem(
            this.purchasedElsewhereStorageKey(shareToken, item.productId, purchase.token),
          );
          this.removePurchasedElsewhereClaimFromState(item.productId, purchase.token);
          this.loadWishlist();
        } else {
          this.errorMessage.set('Could not undo this purchased-elsewhere report. Please try again.');
        }
      },
    });
  }

  private reservationStoragePrefix(shareToken: string, productId: number): string {
    return `${RESERVATION_STORAGE_KEY}${shareToken}_${productId}_`;
  }

  private reservationStorageKey(
    shareToken: string,
    productId: number,
    reservationToken: string,
  ): string {
    return `${this.reservationStoragePrefix(shareToken, productId)}${reservationToken}`;
  }

  private purchasedElsewhereStoragePrefix(shareToken: string, productId: number): string {
    return `${PURCHASED_ELSEWHERE_STORAGE_KEY}${shareToken}_${productId}_`;
  }

  private purchasedElsewhereStorageKey(
    shareToken: string,
    productId: number,
    purchaseToken: string,
  ): string {
    return `${this.purchasedElsewhereStoragePrefix(shareToken, productId)}${purchaseToken}`;
  }

  private readPurchasedElsewhereClaims(
    shareToken: string,
    productId: number,
  ): WishlistGiftPurchaseToken[] {
    const prefix = this.purchasedElsewhereStoragePrefix(shareToken, productId);
    const claims: WishlistGiftPurchaseToken[] = [];
    for (let index = 0; index < sessionStorage.length; index += 1) {
      const key = sessionStorage.key(index);
      if (!key?.startsWith(prefix)) continue;
      const quantity = Number(sessionStorage.getItem(key));
      if (!Number.isSafeInteger(quantity) || quantity < 1) continue;
      claims.push({ token: key.slice(prefix.length), quantity });
    }
    return claims;
  }

  private readReservationClaims(
    shareToken: string,
    productId: number,
  ): WishlistGiftReservationToken[] {
    const prefix = this.reservationStoragePrefix(shareToken, productId);
    const claims: WishlistGiftReservationToken[] = [];
    for (let index = 0; index < sessionStorage.length; index += 1) {
      const key = sessionStorage.key(index);
      if (!key?.startsWith(prefix)) continue;
      const value = sessionStorage.getItem(key) ?? '';
      let quantity = Number(value);
      let expiresAt: string | null = null;
      try {
        const stored = JSON.parse(value) as { quantity?: unknown; expiresAt?: unknown };
        if (typeof stored === 'object' && stored !== null) {
          quantity = Number(stored.quantity);
          expiresAt = typeof stored.expiresAt === 'string' ? stored.expiresAt : null;
        }
      } catch {
        quantity = Number(value);
      }
      claims.push({
        token: key.slice(prefix.length),
        quantity: Number.isInteger(quantity) && quantity > 0 ? quantity : 1,
        expiresAt,
      });
    }

    const legacyKey = `${RESERVATION_STORAGE_KEY}${shareToken}_${productId}`;
    const legacyToken = sessionStorage.getItem(legacyKey);
    if (legacyToken) {
      sessionStorage.removeItem(legacyKey);
      sessionStorage.setItem(this.reservationStorageKey(shareToken, productId, legacyToken), '1');
      claims.push({ token: legacyToken, quantity: 1, expiresAt: null });
    }
    return claims;
  }

  private pruneExpiredReservationClaims(): void {
    const now = Date.now();
    const claimsByProduct = this.reservationClaims();
    const retainedByProduct: Record<number, WishlistGiftReservationToken[]> = {};
    let hasExpiredClaims = false;
    for (const [productIdText, claims] of Object.entries(claimsByProduct)) {
      const productId = Number(productIdText);
      const retained: WishlistGiftReservationToken[] = [];
      for (const claim of claims) {
        const expiry = claim.expiresAt ? Date.parse(claim.expiresAt) : Number.NaN;
        if (!Number.isFinite(expiry) || expiry > now) {
          retained.push(claim);
          continue;
        }
        hasExpiredClaims = true;
        this.removeStoredClaim(productId, claim);
        this.expiredReservationCounts.update((counts) => ({
          ...counts,
          [productId]: (counts[productId] ?? 0) + 1,
        }));
      }
      if (retained.length) retainedByProduct[productId] = retained;
    }
    if (hasExpiredClaims) {
      this.reservationClaims.set(retainedByProduct);
      this.loadWishlist();
    }
  }

  private resolveLegacyReservationExpirations(
    shareToken: string,
    items: SharedWishlistItem[],
    generation: number,
  ): void {
    for (const item of items) {
      const claims = this.reservationClaims()[item.productId] ?? [];
      for (const claim of claims.filter((storedClaim) => storedClaim.expiresAt === null)) {
        this.wishlist.getGiftReservationStatus(claim.token).subscribe({
          next: (status) => {
            if (generation !== this.loadGeneration || this.currentShareToken !== shareToken) return;
            if (!status.available) {
              this.removeStoredClaim(item.productId, claim);
              this.removeClaimFromState(item.productId, claim.token);
              if (status.expired) {
                this.expiredReservationCounts.update((counts) => ({
                  ...counts,
                  [item.productId]: (counts[item.productId] ?? 0) + 1,
                }));
              }
              this.loadWishlist();
              return;
            }
            const updatedClaim = { ...claim, expiresAt: status.expiresAt };
            sessionStorage.setItem(
              this.reservationStorageKey(shareToken, item.productId, claim.token),
              JSON.stringify({
                quantity: updatedClaim.quantity,
                expiresAt: updatedClaim.expiresAt,
              }),
            );
            this.reservationClaims.update((storedClaims) => ({
              ...storedClaims,
              [item.productId]: (storedClaims[item.productId] ?? []).map((storedClaim) =>
                storedClaim.token === claim.token ? updatedClaim : storedClaim,
              ),
            }));
          },
          error: (error: unknown) => {
            if (generation !== this.loadGeneration || this.currentShareToken !== shareToken) return;
            if (this.errorStatus(error) === 404) {
              this.removeStoredClaim(item.productId, claim);
              this.removeClaimFromState(item.productId, claim.token);
              this.loadWishlist();
            } else {
              this.errorMessage.set('Could not verify a saved reservation. Please retry.');
            }
          },
        });
      }
    }
  }

  private removeStoredClaim(productId: number, claim: WishlistGiftReservationToken): void {
    const shareToken = this.currentShareToken;
    if (!shareToken) return;
    sessionStorage.removeItem(this.reservationStorageKey(shareToken, productId, claim.token));
    this.giftRegistryCheckout.removeClaim(claim.token);
    this.giftRegistryCheckout.clearStagedClaims(productId, [claim]);
  }

  private removeClaimFromState(productId: number, token: string): void {
    this.reservationClaims.update((claims) => {
      const retained = (claims[productId] ?? []).filter((claim) => claim.token !== token);
      if (!retained.length) {
        const remainingClaims = { ...claims };
        delete remainingClaims[productId];
        return remainingClaims;
      }
      return { ...claims, [productId]: retained };
    });
  }

  private removePurchasedElsewhereClaimFromState(productId: number, token: string): void {
    this.purchasedElsewhereClaims.update((claims) => {
      const retained = (claims[productId] ?? []).filter((claim) => claim.token !== token);
      if (!retained.length) {
        const remainingClaims = { ...claims };
        delete remainingClaims[productId];
        return remainingClaims;
      }
      return { ...claims, [productId]: retained };
    });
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
