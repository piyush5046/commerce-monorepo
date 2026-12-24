import { HttpClient, HttpHeaders } from '@angular/common/http';
import { computed, effect, inject, Injectable, signal } from '@angular/core';
import {
  concatMap,
  finalize,
  forkJoin,
  from,
  map,
  Observable,
  of,
  Subscription,
  switchMap,
  tap,
  toArray,
  throwError,
} from 'rxjs';
import { environment } from '../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { CartApiResponse } from '../models/cart.model';
import {
  CartItem,
  BuyAgainPreview,
  CheckoutQuote,
  CouponQuote,
  GuestCheckoutRequest,
  GuestCheckoutResponse,
  OrderResponse,
  ShipmentTrackingTimeline,
} from '../models/order.model';
import { Product } from '../models/product.model';

const STORAGE_KEY = 'commerce_cart_v1';
const MERGE_STORAGE_KEY = 'commerce_cart_merge_v1_';
type CartProduct = Pick<Product, 'id' | 'sku' | 'name' | 'price' | 'stockQuantity'> &
  Partial<Omit<Product, 'id' | 'sku' | 'name' | 'price' | 'stockQuantity'>>;

interface CartMergeTarget {
  productId: number;
  quantity: number;
}

interface GuestProductSnapshot {
  price: number;
  stockQuantity: number;
}

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly apiUrl = `${environment.apiBaseUrl}/cart`;
  private readonly itemsSignal = signal<CartItem[]>(this.readGuestCart());
  private activeSession: string | null = null;
  private syncGeneration = 0;
  private syncSubscription: Subscription | null = null;

  readonly items = this.itemsSignal.asReadonly();
  readonly totalCount = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.quantity, 0),
  );
  readonly subtotal = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.price * item.quantity, 0),
  );
  readonly loading = signal(false);
  readonly syncing = signal(false);
  readonly updating = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly syncFailed = signal(false);
  readonly syncNotice = signal<string | null>(null);

  constructor() {
    effect(() => this.activateSession(this.auth.token(), this.auth.email()));
  }

  addProduct(product: CartProduct, quantity = 1): void {
    if (this.blockMutationWhileSyncing()) return;
    if (!Number.isSafeInteger(quantity) || quantity < 1) {
      this.errorMessage.set('Choose a valid quantity before adding this item.');
      return;
    }

    if (this.auth.token()) {
      this.mutateCart(
        this.http.post<CartApiResponse>(`${this.apiUrl}/items/${product.id}`, { quantity }),
      );
      return;
    }

    const current = [...this.itemsSignal()];
    const idx = current.findIndex((item) => item.productId === product.id);
    if (idx >= 0) {
      current[idx] = { ...current[idx], quantity: current[idx].quantity + quantity };
    } else {
      current.push({
        productId: product.id,
        sku: product.sku,
        name: product.name,
        price: product.price,
        quantity,
        availableStock: product.stockQuantity,
        size: product.variantSize,
        color: product.variantColor,
      });
    }
    this.saveGuestCart(current);
  }

  updateQuantity(productId: number, quantity: number): void {
    if (this.blockMutationWhileSyncing()) return;
    if (quantity <= 0) {
      this.removeItem(productId);
      return;
    }

    if (this.auth.token()) {
      this.mutateCart(
        this.http.put<CartApiResponse>(`${this.apiUrl}/items/${productId}`, { quantity }),
      );
      return;
    }

    this.saveGuestCart(
      this.itemsSignal().map((item) =>
        item.productId === productId ? { ...item, quantity } : item,
      ),
    );
  }

  removeItem(productId: number): void {
    if (this.blockMutationWhileSyncing()) return;
    const session = this.currentSessionKey();
    if (session) {
      this.updating.set(true);
      this.errorMessage.set(null);
      this.http
        .delete<void>(`${this.apiUrl}/items/${productId}`)
        .pipe(
          switchMap(() => this.http.get<CartApiResponse>(this.apiUrl)),
          finalize(() => this.updating.set(false)),
        )
        .subscribe({
          next: (response) => {
            if (this.isCurrentSession(session)) this.applyCartResponse(response);
          },
          error: (error) => {
            if (this.isCurrentSession(session)) {
              this.errorMessage.set(
                this.getErrorMessage(error, 'Could not remove this cart item.'),
              );
            }
          },
        });
      return;
    }

    this.saveGuestCart(this.itemsSignal().filter((item) => item.productId !== productId));
  }

  clear(): void {
    const session = this.currentSessionKey();
    if (session) {
      this.updating.set(true);
      this.http
        .delete<void>(this.apiUrl)
        .pipe(finalize(() => this.updating.set(false)))
        .subscribe({
          next: () => {
            if (this.isCurrentSession(session)) this.itemsSignal.set([]);
          },
          error: (error) => {
            if (this.isCurrentSession(session)) {
              this.errorMessage.set(this.getErrorMessage(error, 'Could not clear the cart.'));
            }
          },
        });
      return;
    }
    this.saveGuestCart([]);
  }

  refresh(): Observable<CartItem[]> {
    const session = this.currentSessionKey();
    if (!session) {
      return throwError(() => new Error('Sign in to refresh your cart.'));
    }
    this.loading.set(true);
    this.errorMessage.set(null);
    return this.http.get<CartApiResponse>(this.apiUrl).pipe(
      map((response) => {
        if (!this.isCurrentSession(session))
          throw new Error('Your session changed before the cart refreshed.');
        this.applyCartResponse(response);
        return this.itemsSignal();
      }),
      tap(() => this.errorMessage.set(null)),
      finalize(() => this.loading.set(false)),
    );
  }

  previewBuyAgain(orderId: number): Observable<BuyAgainPreview> {
    return this.http.get<BuyAgainPreview>(`${this.apiUrl}/buy-again/${orderId}`);
  }

  buyAgain(orderId: number, preview: BuyAgainPreview, itemIds: number[]): Observable<void> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in before updating your cart.'));
    if (this.syncFailed() || this.blockMutationWhileSyncing()) {
      return throwError(() => new Error('Wait for your cart to finish syncing before continuing.'));
    }
    this.updating.set(true);
    this.errorMessage.set(null);
    return this.http.post<CartApiResponse>(`${this.apiUrl}/buy-again/${orderId}`, {
      cartVersion: preview.cartVersion,
      items: preview.items.filter(item => itemIds.includes(item.orderItemId))
        .map(item => ({ orderItemId: item.orderItemId, currentPrice: item.currentPrice })),
    }).pipe(
      tap(response => {
        if (!this.isCurrentSession(session)) throw new Error('Your session changed before the cart updated.');
        this.applyCartResponse(response);
      }),
      map(() => undefined),
      finalize(() => this.updating.set(false)),
    );
  }

  previewCoupon(code: string): Observable<CouponQuote> {
    return this.http.post<CouponQuote>(`${this.apiUrl}/coupon/preview`, { code });
  }

  quoteCheckout(
    shippingAddressId: number,
    couponCode?: string | null,
    shippingOptionCode = 'STANDARD',
  ): Observable<CheckoutQuote> {
    return this.http.post<CheckoutQuote>(`${this.apiUrl}/checkout/quote`, {
      shippingAddressId,
      ...(couponCode ? { couponCode } : {}),
      shippingOptionCode,
    });
  }

  checkout(
    shippingAddressId: number,
    idempotencyKey: string,
    couponCode?: string | null,
    shippingOptionCode = 'STANDARD',
    quotedTotalAmount?: number,
    quotedCurrency?: string,
    giftReservationTokens: string[] = [],
  ): Observable<OrderResponse> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in before checking out.'));
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    this.updating.set(true);
    this.errorMessage.set(null);
    return this.http
      .post<OrderResponse>(
        `${this.apiUrl}/checkout`,
        {
          shippingAddressId,
          ...(couponCode ? { couponCode } : {}),
          shippingOptionCode,
          ...(quotedTotalAmount !== undefined ? { quotedTotalAmount } : {}),
          ...(quotedCurrency !== undefined ? { quotedCurrency } : {}),
          ...(giftReservationTokens.length ? { giftReservationTokens } : {}),
        },
        { headers },
      )
      .pipe(
        tap(() => {
          if (!this.isCurrentSession(session)) return;
          this.itemsSignal.set([]);
          this.errorMessage.set(null);
        }),
        finalize(() => this.updating.set(false)),
      );
  }

  quoteGuestCheckout(request: GuestCheckoutRequest): Observable<CheckoutQuote> {
    return this.http.post<CheckoutQuote>(`${environment.apiBaseUrl}/guest-orders/quote`, request);
  }

  guestCheckout(request: GuestCheckoutRequest, idempotencyKey: string): Observable<GuestCheckoutResponse> {
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<GuestCheckoutResponse>(`${environment.apiBaseUrl}/guest-orders`, request, { headers });
  }

  getGuestOrder(token: string): Observable<{ order: OrderResponse }> {
    return this.http.get<{ order: OrderResponse }>(`${environment.apiBaseUrl}/guest-orders`, {
      params: { token },
    });
  }

  getGuestShipmentEvents(token: string, page: number): Observable<ShipmentTrackingTimeline> {
    return this.http.get<ShipmentTrackingTimeline>(`${environment.apiBaseUrl}/guest-orders/shipment-events`, {
      params: { token, page, size: 50 },
    });
  }

  retrySync(): void {
    const token = this.auth.token();
    const email = this.auth.email();
    if (token && email) {
      this.startAuthenticatedSync(email, this.syncGeneration);
    }
  }

  discardGuestCart(): void {
    const email = this.auth.email();
    if (!this.auth.token() || !email) return;
    localStorage.removeItem(STORAGE_KEY);
    localStorage.removeItem(`${MERGE_STORAGE_KEY}${email.toLowerCase()}`);
    this.syncNotice.set(null);
    this.startAuthenticatedSync(email, this.syncGeneration);
  }

  private activateSession(token: string | null, email: string | null): void {
    const session = token && email ? `${email}:${token}` : null;
    if (session === this.activeSession) return;

    this.activeSession = session;
    this.syncGeneration += 1;
    this.syncSubscription?.unsubscribe();
    this.syncSubscription = null;
    this.errorMessage.set(null);
    this.syncFailed.set(false);
    this.syncNotice.set(null);

    if (!token || !email) {
      this.loading.set(false);
      this.syncing.set(false);
      this.itemsSignal.set(this.readGuestCart());
      return;
    }

    this.startAuthenticatedSync(email, this.syncGeneration);
  }

  private startAuthenticatedSync(email: string, generation: number): void {
    this.syncSubscription?.unsubscribe();
    this.loading.set(true);
    this.syncing.set(true);
    this.syncFailed.set(false);
    this.errorMessage.set(null);
    const mergeKey = `${MERGE_STORAGE_KEY}${email.toLowerCase()}`;

    this.syncSubscription = this.http
      .get<CartApiResponse>(this.apiUrl)
      .pipe(
        tap((response) => {
          if (generation === this.syncGeneration) this.applyCartResponse(response);
        }),
        switchMap((response) => {
          return this.loadMergePlan(mergeKey, response).pipe(
            switchMap((targets) => this.applyMergePlan(targets, generation, response)),
          );
        }),
      )
      .subscribe({
        next: (response) => {
          if (generation !== this.syncGeneration) return;
          this.applyCartResponse(response);
          localStorage.removeItem(STORAGE_KEY);
          localStorage.removeItem(mergeKey);
          this.loading.set(false);
          this.syncing.set(false);
          this.syncFailed.set(false);
          this.errorMessage.set(null);
        },
        error: (error) => {
          if (generation !== this.syncGeneration) return;
          this.loading.set(false);
          this.syncing.set(false);
          this.syncFailed.set(true);
          this.errorMessage.set(
            `${this.getErrorMessage(error, 'Could not sync your cart.')} Your guest cart is saved; retry to continue.`,
          );
        },
      });
  }

  private loadMergePlan(
    mergeKey: string,
    remoteCart: CartApiResponse,
  ): Observable<CartMergeTarget[]> {
    const savedPlan = this.readMergePlan(mergeKey);
    const guestItems = this.readGuestCart();
    const productIds =
      savedPlan?.map((item) => item.productId) ?? guestItems.map((item) => item.productId);

    return this.fetchGuestOnlyProducts(remoteCart, productIds).pipe(
      map((products) => {
        this.noteChangedGuestPrices(remoteCart, guestItems, products);
        return savedPlan === null
          ? this.buildMergePlan(remoteCart, guestItems, products)
          : this.refreshMergePlan(remoteCart, savedPlan, products);
      }),
      tap((targets) => {
        if (targets.length > 0) localStorage.setItem(mergeKey, JSON.stringify(targets));
      }),
    );
  }

  private fetchGuestOnlyProducts(
    remoteCart: CartApiResponse,
    productIds: number[],
  ): Observable<Map<number, GuestProductSnapshot>> {
    const existingIds = new Set(remoteCart.items.map((item) => item.productId));
    const guestOnlyIds = [...new Set(productIds.filter((id) => !existingIds.has(id)))];
    const requests = guestOnlyIds.map((id) =>
      this.http.get<Product>(`${environment.apiBaseUrl}/products/${id}`),
    );
    return requests.length
      ? forkJoin(requests).pipe(
          map(
            (products) =>
              new Map<number, GuestProductSnapshot>(
                products.map((product) => [
                  product.id,
                  { price: product.price, stockQuantity: product.stockQuantity },
                ]),
              ),
          ),
        )
      : of(new Map<number, GuestProductSnapshot>());
  }

  private applyMergePlan(
    targets: CartMergeTarget[],
    generation: number,
    originalCart: CartApiResponse,
  ): Observable<CartApiResponse> {
    if (targets.length === 0) return of(originalCart);
    return from(targets).pipe(
      concatMap((target) => {
        const existing = this.itemsSignal().find((item) => item.productId === target.productId);
        if (target.quantity === 0 || (existing && existing.quantity >= target.quantity)) {
          return of(null);
        }
        const request = existing
          ? this.http.put<CartApiResponse>(`${this.apiUrl}/items/${target.productId}`, {
              quantity: target.quantity,
            })
          : this.http.post<CartApiResponse>(`${this.apiUrl}/items/${target.productId}`, {
              quantity: target.quantity,
            });
        return request.pipe(
          tap((cart) => {
            if (generation === this.syncGeneration) this.applyCartResponse(cart);
          }),
        );
      }),
      toArray(),
      switchMap(() => this.http.get<CartApiResponse>(this.apiUrl)),
    );
  }

  private buildMergePlan(
    remoteCart: CartApiResponse,
    guestItems: CartItem[],
    guestOnlyProducts: Map<number, GuestProductSnapshot>,
  ): CartMergeTarget[] {
    const remoteByProduct = new Map(remoteCart.items.map((item) => [item.productId, item]));
    const guestQuantities = new Map<number, number>();
    for (const item of guestItems) {
      guestQuantities.set(
        item.productId,
        (guestQuantities.get(item.productId) ?? 0) + item.quantity,
      );
    }

    const targets = [...guestQuantities].map(([productId, guestQuantity]) => {
      const current = remoteByProduct.get(productId);
      const requestedQuantity = (current?.quantity ?? 0) + guestQuantity;
      const availableStock =
        current?.availableStock ?? guestOnlyProducts.get(productId)?.stockQuantity;
      const quantity = this.capMergeQuantity(
        requestedQuantity,
        current?.quantity ?? 0,
        availableStock,
      );
      return { productId, quantity };
    });
    return targets;
  }

  private refreshMergePlan(
    remoteCart: CartApiResponse,
    savedPlan: CartMergeTarget[],
    guestOnlyProducts: Map<number, GuestProductSnapshot>,
  ): CartMergeTarget[] {
    const remoteByProduct = new Map(remoteCart.items.map((item) => [item.productId, item]));
    return savedPlan.map((target) => {
      const current = remoteByProduct.get(target.productId);
      const availableStock =
        current?.availableStock ?? guestOnlyProducts.get(target.productId)?.stockQuantity;
      return {
        productId: target.productId,
        quantity: this.capMergeQuantity(target.quantity, current?.quantity ?? 0, availableStock),
      };
    });
  }

  private noteChangedGuestPrices(
    remoteCart: CartApiResponse,
    guestItems: CartItem[],
    guestOnlyProducts: Map<number, GuestProductSnapshot>,
  ): void {
    const remoteByProduct = new Map(remoteCart.items.map((item) => [item.productId, item]));
    const changed = guestItems.some((item) => {
      if (!Number.isFinite(item.price)) return false;
      const currentPrice =
        remoteByProduct.get(item.productId)?.unitPrice ??
        guestOnlyProducts.get(item.productId)?.price;
      return (
        currentPrice !== undefined &&
        Math.round(item.price * 100) !== Math.round(currentPrice * 100)
      );
    });
    if (changed) {
      this.addSyncNotice(
        'Some guest-cart prices changed. Review the current prices before checkout.',
      );
    }
  }

  private capMergeQuantity(
    requestedQuantity: number,
    currentQuantity: number,
    availableStock?: number,
  ): number {
    const quantity =
      availableStock === undefined
        ? requestedQuantity
        : Math.max(currentQuantity, Math.min(requestedQuantity, availableStock));
    if (quantity < requestedQuantity) {
      this.addSyncNotice('Some guest-cart quantities were reduced to match current stock.');
    }
    return quantity;
  }

  private addSyncNotice(notice: string): void {
    const current = this.syncNotice();
    if (!current) {
      this.syncNotice.set(notice);
    } else if (!current.includes(notice)) {
      this.syncNotice.set(`${current} ${notice}`);
    }
  }

  private readMergePlan(key: string): CartMergeTarget[] | null {
    try {
      const raw = localStorage.getItem(key);
      if (!raw) return null;
      const parsed = JSON.parse(raw) as CartMergeTarget[];
      if (
        !Array.isArray(parsed) ||
        parsed.some(
          (item) =>
            !Number.isInteger(item.productId) ||
            !Number.isInteger(item.quantity) ||
            item.quantity < 0,
        )
      ) {
        localStorage.removeItem(key);
        return null;
      }
      return parsed;
    } catch {
      localStorage.removeItem(key);
      return null;
    }
  }

  private mutateCart(request: Observable<CartApiResponse>): void {
    const session = this.currentSessionKey();
    if (!session) return;
    this.updating.set(true);
    this.errorMessage.set(null);
    request.pipe(finalize(() => this.updating.set(false))).subscribe({
      next: (response) => {
        if (!this.isCurrentSession(session)) return;
        this.applyCartResponse(response);
        this.errorMessage.set(null);
      },
      error: (error) => {
        if (this.isCurrentSession(session)) {
          this.errorMessage.set(this.getErrorMessage(error, 'Could not update your cart.'));
        }
      },
    });
  }

  private blockMutationWhileSyncing(): boolean {
    if (!this.loading() && !this.syncing() && !this.updating()) return false;
    this.errorMessage.set(
      'Please wait for the current cart operation to finish before changing it.',
    );
    return true;
  }

  private applyCartResponse(response: CartApiResponse): void {
    this.itemsSignal.set(
      response.items.map((item) => ({
        productId: item.productId,
        sku: item.sku,
        name: item.productName,
        price: item.unitPrice,
        quantity: item.quantity,
        availableStock: item.availableStock,
        size: item.variantSize,
        color: item.variantColor,
      })),
    );
  }

  private saveGuestCart(items: CartItem[]): void {
    this.itemsSignal.set(items);
    localStorage.setItem(STORAGE_KEY, JSON.stringify(items));
    this.errorMessage.set(null);
  }

  private readGuestCart(): CartItem[] {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      return raw ? (JSON.parse(raw) as CartItem[]) : [];
    } catch {
      return [];
    }
  }

  private getErrorMessage(error: unknown, fallback: string): string {
    if (typeof error === 'object' && error !== null && 'error' in error) {
      const responseError = error.error;
      if (
        typeof responseError === 'object' &&
        responseError !== null &&
        'message' in responseError &&
        typeof responseError.message === 'string'
      ) {
        return responseError.message;
      }
    }
    return fallback;
  }

  private currentSessionKey(): string | null {
    const token = this.auth.token();
    const email = this.auth.email();
    return token && email ? `${email}:${token}` : null;
  }

  private isCurrentSession(session: string): boolean {
    return this.currentSessionKey() === session;
  }
}
