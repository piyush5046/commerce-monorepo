import { HttpClient } from '@angular/common/http';
import { effect, inject, Injectable, signal } from '@angular/core';
import { catchError, Observable, Subscription, tap, throwError } from 'rxjs';
import { environment } from '../../environments/environment';
import { AuthService } from '../auth/auth.service';
import {
  SharedWishlistResponse,
  WishlistItem,
  WishlistGiftPurchaseToken,
  WishlistGiftReservationStatus,
  WishlistGiftReservationToken,
  WishlistPriority,
  WishlistShareStatus,
  WishlistShareToken,
} from '../models/wishlist.model';

@Injectable({ providedIn: 'root' })
export class WishlistService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly apiUrl = `${environment.apiBaseUrl}/wishlist`;
  private activeSession: string | null = null;
  private requestGeneration = 0;
  private loadSubscription: Subscription | null = null;
  private shareStatusSubscription: Subscription | null = null;

  readonly items = signal<WishlistItem[]>([]);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly shareActive = signal(false);
  readonly shareStatusLoading = signal(false);
  readonly shareError = signal<string | null>(null);
  readonly shareToken = signal<string | null>(null);
  readonly registryClosed = signal(false);
  readonly registryEventName = signal<string | null>(null);
  readonly registryEventDate = signal<string | null>(null);
  readonly registryEventNote = signal<string | null>(null);
  readonly registryEventReminderEnabled = signal(true);
  readonly registryEventReminderDaysBefore = signal(7);

  constructor() {
    effect(() => this.activateSession(this.auth.token(), this.auth.email()));
  }

  reload(): void {
    const session = this.currentSessionKey();
    if (!session) {
      this.items.set([]);
      this.loading.set(false);
      return;
    }
    this.loadForSession(session);
  }

  isSaved(productId: number): boolean {
    return this.items().some((item) => item.productId === productId);
  }

  isSubscribed(productId: number): boolean {
    return this.items().some(
      (item) => item.productId === productId && item.notifyWhenAvailable,
    );
  }

  isPriceDropSubscribed(productId: number): boolean {
    return this.items().some(
      (item) => item.productId === productId && item.notifyOnPriceDrop,
    );
  }

  addProduct(productId: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.post<WishlistItem>(`${this.apiUrl}/${productId}`, {}).pipe(
      tap((item) => {
        if (this.activeSession === session) this.upsert(item);
      }),
      catchError((error: unknown) => this.fail(error, 'Could not save this product.')),
    );
  }

  removeProduct(productId: number): Observable<void> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.delete<void>(`${this.apiUrl}/${productId}`).pipe(
      tap(() => {
        if (this.activeSession === session) {
          this.items.update((items) => items.filter((item) => item.productId !== productId));
        }
      }),
      catchError((error: unknown) => this.fail(error, 'Could not remove this product.')),
    );
  }

  clearGiftReservation(productId: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .delete<WishlistItem>(`${this.apiUrl}/${productId}/gift-reservation`)
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not clear this gift reservation.'),
        ),
      );
  }

  removePurchasedElsewhereReport(productId: number, reportId: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registry.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .delete<WishlistItem>(`${this.apiUrl}/${productId}/purchased-elsewhere/${reportId}`)
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not remove this purchased-elsewhere report.'),
        ),
      );
  }

  setGiftQuantity(productId: number, desiredQuantity: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .put<WishlistItem>(`${this.apiUrl}/${productId}/gift-quantity`, { desiredQuantity })
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not update the desired gift quantity.'),
        ),
      );
  }

  setPriority(productId: number, priority: WishlistPriority): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .put<WishlistItem>(`${this.apiUrl}/${productId}/priority`, { priority })
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not update the gift priority.'),
        ),
      );
  }

  setGiftNote(productId: number, giftNote: string): Observable<WishlistItem> {
      const session = this.currentSessionKey();
      if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
      this.stopLoad();
      this.errorMessage.set(null);
      return this.http
        .put<WishlistItem>(`${this.apiUrl}/${productId}/gift-note`, { giftNote })
        .pipe(
          tap((item) => {
            if (this.activeSession === session) this.upsert(item);
          }),
          catchError((error: unknown) =>
            this.fail(error, 'Could not save the gift preference.'),
          ),
        );
  }

  setGiftCategory(productId: number, giftCategory: string): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .put<WishlistItem>(`${this.apiUrl}/${productId}/gift-category`, { giftCategory })
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not save the gift category.'),
        ),
      );
  }

  setStockAlert(productId: number, notifyWhenAvailable: boolean): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .put<WishlistItem>(`${this.apiUrl}/${productId}/stock-alert`, { notifyWhenAvailable })
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) => this.fail(error, 'Could not update the stock alert.')),
      );
  }

  setPriceDropAlert(productId: number, notifyOnPriceDrop: boolean): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage wishlist alerts.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.put<WishlistItem>(
      `${this.apiUrl}/${productId}/price-drop-alert`,
      { notifyOnPriceDrop },
    ).pipe(
      tap((item) => {
        if (this.activeSession === session) this.upsert(item);
      }),
      catchError((error: unknown) => this.fail(error, 'Could not update the price-drop alert.')),
    );
  }

  createShareLink(): Observable<WishlistShareToken> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to share your wishlist.'));
    this.stopShareStatusLoad();
    this.shareError.set(null);
    return this.http.post<WishlistShareToken>(`${this.apiUrl}/share`, {}).pipe(
      tap(({ token }) => {
        if (this.activeSession === session) {
          this.shareActive.set(true);
          this.shareToken.set(token);
        }
      }),
      catchError((error: unknown) => this.failShare(error, 'Could not create a wishlist share link.')),
    );
  }

  revokeShareLink(): Observable<void> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist link.'));
    this.stopShareStatusLoad();
    this.shareError.set(null);
    return this.http.delete<void>(`${this.apiUrl}/share`).pipe(
      tap(() => {
        if (this.activeSession === session) {
          this.shareActive.set(false);
          this.shareToken.set(null);
        }
      }),
      catchError((error: unknown) => this.failShare(error, 'Could not revoke the wishlist share link.')),
    );
  }

  updateRegistryEvent(
    eventName: string,
    eventDate: string,
    eventNote: string,
  ): Observable<WishlistShareStatus> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registry.'));
    this.stopShareStatusLoad();
    this.shareError.set(null);
    return this.http.put<WishlistShareStatus>(`${this.apiUrl}/share/event`, {
      eventName,
      eventDate: eventDate || null,
      eventNote,
    }).pipe(
      tap((status) => {
        if (this.activeSession === session) this.applyShareStatus(status);
      }),
      catchError((error: unknown) =>
        this.failShare(error, 'Could not save gift registry event details.'),
      ),
    );
  }

  updateRegistryReminderSettings(
    enabled: boolean,
    daysBefore: number,
  ): Observable<WishlistShareStatus> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registry.'));
    this.stopShareStatusLoad();
    this.shareError.set(null);
    return this.http.put<WishlistShareStatus>(`${this.apiUrl}/share/reminder-settings`, {
      enabled,
      daysBefore,
    }).pipe(
      tap((status) => {
        if (this.activeSession === session) this.applyShareStatus(status);
      }),
      catchError((error: unknown) =>
        this.failShare(error, 'Could not update gift registry reminder settings.'),
      ),
    );
  }

  setRegistryClosed(closed: boolean): Observable<WishlistShareStatus> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registry.'));
    this.stopShareStatusLoad();
    this.shareError.set(null);
    return this.http.put<WishlistShareStatus>(`${this.apiUrl}/share/closed`, { closed }).pipe(
      tap((status) => {
        if (this.activeSession === session) this.applyShareStatus(status);
      }),
      catchError((error: unknown) =>
        this.failShare(error, 'Could not update gift registry status.'),
      ),
    );
  }

  getSharedWishlist(token: string): Observable<SharedWishlistResponse> {
    return this.http.get<SharedWishlistResponse>(
      `${environment.apiBaseUrl}/shared-wishlists/${encodeURIComponent(token)}`,
    );
  }

  reserveGift(
    token: string,
    productId: number,
    quantity = 1,
  ): Observable<WishlistGiftReservationToken> {
    return this.http.post<WishlistGiftReservationToken>(
      `${environment.apiBaseUrl}/shared-wishlists/${encodeURIComponent(token)}`
        + `/products/${productId}/reservation`,
      { quantity },
    );
  }

  markGiftPurchasedElsewhere(
    token: string,
    productId: number,
    quantity = 1,
  ): Observable<WishlistGiftPurchaseToken> {
    return this.http.post<WishlistGiftPurchaseToken>(
      `${environment.apiBaseUrl}/shared-wishlists/${encodeURIComponent(token)}`
        + `/products/${productId}/purchased-elsewhere`,
      { quantity },
    );
  }

  cancelGiftPurchasedElsewhere(token: string): Observable<void> {
    return this.http.delete<void>(
      `${environment.apiBaseUrl}/shared-wishlists/purchased-elsewhere/${encodeURIComponent(token)}`,
    );
  }

  cancelGiftReservation(token: string): Observable<void> {
    return this.http.delete<void>(
      `${environment.apiBaseUrl}/shared-wishlists/reservations/${encodeURIComponent(token)}`,
    );
  }

  getGiftReservationStatus(token: string): Observable<WishlistGiftReservationStatus> {
    return this.http.get<WishlistGiftReservationStatus>(
      `${environment.apiBaseUrl}/shared-wishlists/reservations/${encodeURIComponent(token)}`,
    );
  }

  private activateSession(token: string | null, email: string | null): void {
    const session = token && email ? `${email}:${token}` : null;
    if (session === this.activeSession) return;

    this.activeSession = session;
    this.requestGeneration += 1;
    this.loadSubscription?.unsubscribe();
    this.loadSubscription = null;
    this.stopShareStatusLoad();
    this.items.set([]);
    this.errorMessage.set(null);
    this.shareActive.set(false);
    this.shareError.set(null);
    this.shareToken.set(null);
    this.registryClosed.set(false);
    this.registryEventName.set(null);
    this.registryEventDate.set(null);
    this.registryEventNote.set(null);
    this.registryEventReminderEnabled.set(true);
    this.registryEventReminderDaysBefore.set(7);
    if (session) {
      this.loadForSession(session);
    } else {
      this.loading.set(false);
    }
  }

  private loadForSession(session: string): void {
    this.requestGeneration += 1;
    const generation = this.requestGeneration;
    this.loadSubscription?.unsubscribe();
    this.loading.set(true);
    this.errorMessage.set(null);
    this.loadSubscription = this.http.get<WishlistItem[]>(this.apiUrl).subscribe({
      next: (items) => {
        if (generation !== this.requestGeneration || this.activeSession !== session) return;
        this.items.set(items);
        this.loading.set(false);
        this.loadShareStatus(session);
      },
      error: (error: unknown) => {
        if (generation !== this.requestGeneration || this.activeSession !== session) return;
        this.errorMessage.set(this.getErrorMessage(error, 'Could not load your wishlist.'));
        this.loading.set(false);
      },
    });
  }

  private stopLoad(): void {
    this.requestGeneration += 1;
    this.loadSubscription?.unsubscribe();
    this.loadSubscription = null;
    this.loading.set(false);
  }

  private loadShareStatus(session: string): void {
    this.stopShareStatusLoad();
    this.shareError.set(null);
    this.shareStatusLoading.set(true);
    this.shareStatusSubscription = this.http
      .get<WishlistShareStatus>(`${this.apiUrl}/share`)
      .subscribe({
        next: (status) => {
          if (this.activeSession !== session) return;
          this.applyShareStatus(status);
          this.shareStatusLoading.set(false);
        },
        error: (error: unknown) => {
          if (this.activeSession !== session) return;
          this.shareError.set(this.getErrorMessage(error, 'Could not load wishlist share status.'));
          this.shareStatusLoading.set(false);
        },
      });
  }

  private stopShareStatusLoad(): void {
    this.shareStatusSubscription?.unsubscribe();
    this.shareStatusSubscription = null;
    this.shareStatusLoading.set(false);
  }

  private applyShareStatus(status: WishlistShareStatus): void {
    this.shareActive.set(status.active);
    this.registryClosed.set(status.closed);
    this.registryEventName.set(status.eventName);
    this.registryEventDate.set(status.eventDate);
    this.registryEventNote.set(status.eventNote);
    this.registryEventReminderEnabled.set(status.eventReminderEnabled);
    this.registryEventReminderDaysBefore.set(status.eventReminderDaysBefore);
  }

  private upsert(item: WishlistItem): void {
    this.items.update((items) => [
      item,
      ...items.filter((current) => current.productId !== item.productId),
    ]);
    this.errorMessage.set(null);
  }

  private currentSessionKey(): string | null {
    const token = this.auth.token();
    const email = this.auth.email();
    return token && email ? `${email}:${token}` : null;
  }

  private fail(error: unknown, fallback: string): Observable<never> {
    this.errorMessage.set(this.getErrorMessage(error, fallback));
    return throwError(() => error);
  }

  private failShare(error: unknown, fallback: string): Observable<never> {
    this.shareError.set(this.getErrorMessage(error, fallback));
    return throwError(() => error);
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
}
