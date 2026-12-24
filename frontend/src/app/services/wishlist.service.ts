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
  WishlistRegistry,
  WishlistPriority,
  WishlistShareStatus,
  WishlistShareToken,
  WishlistRegistryInvitation,
  WishlistRegistryCollaborator,
  WishlistRegistryActivity,
  VariantStockAlertStatus,
  VariantPriceDropAlertStatus,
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
  private invitationSubscription: Subscription | null = null;
  private collaboratorSubscription: Subscription | null = null;
  private activitySubscription: Subscription | null = null;

  readonly items = signal<WishlistItem[]>([]);
  readonly registries = signal<WishlistRegistry[]>([]);
  readonly pendingInvitations = signal<WishlistRegistryInvitation[]>([]);
  readonly collaborators = signal<WishlistRegistryCollaborator[]>([]);
  readonly activity = signal<WishlistRegistryActivity[]>([]);
  readonly activityLoading = signal(false);
  readonly activityError = signal<string | null>(null);
  readonly selectedRegistryId = signal<number | null>(null);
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
      this.registries.set([]);
      this.pendingInvitations.set([]);
      this.collaborators.set([]);
      this.selectedRegistryId.set(null);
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

  selectRegistry(registryId: number): void {
    if (!this.registries().some((registry) => registry.id === registryId)) return;
    if (this.selectedRegistryId() === registryId) return;
    this.selectedRegistryId.set(registryId);
    this.shareToken.set(null);
    const session = this.currentSessionKey();
    if (session) this.loadForSession(session);
  }

  createRegistry(name: string): Observable<WishlistRegistry> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registries.'));
    this.errorMessage.set(null);
    return this.http.post<WishlistRegistry>(`${this.apiUrl}/registries`, { name }).pipe(
      tap((registry) => {
        if (this.activeSession !== session) return;
        this.registries.update((registries) => [...registries, registry]);
        this.selectedRegistryId.set(registry.id);
        this.loadForSession(session);
      }),
      catchError((error: unknown) => this.fail(error, 'Could not create a gift registry.')),
    );
  }

  acceptInvitation(invitationId: number): Observable<WishlistRegistry> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage registry invitations.'));
    return this.http
      .post<WishlistRegistry>(
        `${this.apiUrl}/collaborator-invitations/${invitationId}/accept`,
        {},
      )
      .pipe(
        tap(() => {
          if (this.activeSession !== session) return;
          this.pendingInvitations.update((items) => items.filter((item) => item.id !== invitationId));
          this.loadForSession(session);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not accept this registry invitation.'),
        ),
      );
  }

  declineInvitation(invitationId: number): Observable<void> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage registry invitations.'));
    return this.http
      .post<void>(
        `${this.apiUrl}/collaborator-invitations/${invitationId}/decline`,
        {},
      )
      .pipe(
        tap(() => {
          if (this.activeSession === session) {
            this.pendingInvitations.update((items) =>
              items.filter((item) => item.id !== invitationId),
            );
          }
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not decline this registry invitation.'),
        ),
      );
  }

  inviteCollaborator(email: string): Observable<WishlistRegistryCollaborator> {
    const session = this.currentSessionKey();
    const registryId = this.selectedRegistryId();
    if (!session || registryId === null) {
      return throwError(() => new Error('Select a registry to invite a co-manager.'));
    }
    return this.http
      .post<WishlistRegistryCollaborator>(
        `${this.apiUrl}/registries/${registryId}/collaborators`,
        { email },
      )
      .pipe(
        tap((collaborator) => {
          if (this.activeSession === session && this.selectedRegistryId() === registryId) {
            this.collaborators.update((items) => [...items, collaborator]);
          }
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not invite this co-manager.'),
        ),
      );
  }

  revokeCollaborator(userId: number): Observable<void> {
    const session = this.currentSessionKey();
    const registryId = this.selectedRegistryId();
    if (!session || registryId === null) {
      return throwError(() => new Error('Select a registry to manage co-managers.'));
    }
    return this.http
      .delete<void>(`${this.apiUrl}/registries/${registryId}/collaborators/${userId}`)
      .pipe(
        tap(() => {
          if (this.activeSession === session && this.selectedRegistryId() === registryId) {
            this.collaborators.update((items) => items.filter((item) => item.userId !== userId));
          }
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not revoke this co-manager.'),
        ),
      );
  }

  loadActivity(): void {
    const session = this.currentSessionKey();
    const registryId = this.selectedRegistryId();
    this.activitySubscription?.unsubscribe();
    this.activity.set([]);
    this.activityError.set(null);
    if (!session || registryId === null) {
      this.activityLoading.set(false);
      return;
    }

    this.activityLoading.set(true);
    this.activitySubscription = this.http
      .get<WishlistRegistryActivity[]>(`${this.apiUrl}/registries/${registryId}/activity`)
      .subscribe({
        next: (activities) => {
          if (this.activeSession === session && this.selectedRegistryId() === registryId) {
            this.activity.set(activities);
            this.activityLoading.set(false);
          }
        },
        error: (error: unknown) => {
          if (this.activeSession === session && this.selectedRegistryId() === registryId) {
            this.activityError.set(
              this.getErrorMessage(error, 'Could not load registry activity.'),
            );
            this.activityLoading.set(false);
          }
        },
      });
  }

  addProduct(productId: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.post<WishlistItem>(this.registryUrl(`/${productId}`), {}).pipe(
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
    return this.http.delete<void>(this.registryUrl(`/${productId}`)).pipe(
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
      .delete<WishlistItem>(this.registryUrl(`/${productId}/gift-reservation`))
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
      .delete<WishlistItem>(
        this.registryUrl(`/${productId}/purchased-elsewhere/${reportId}`),
      )
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) =>
          this.fail(error, 'Could not remove this purchased-elsewhere report.'),
        ),
      );
  }

  updateGiftThankYou(
    productId: number,
    purchaseId: number,
    thanked: boolean,
    note: string | null,
  ): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your gift registry.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.put<WishlistItem>(
      this.registryUrl(`/${productId}/gift-thank-you/${purchaseId}`),
      { thanked, note },
    ).pipe(
      tap((item) => {
        if (this.activeSession === session) this.upsert(item);
      }),
      catchError((error: unknown) =>
        this.fail(error, 'Could not update this gift thank-you.'),
      ),
    );
  }

  setGiftQuantity(productId: number, desiredQuantity: number): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage your wishlist.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http
      .put<WishlistItem>(this.registryUrl(`/${productId}/gift-quantity`), { desiredQuantity })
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
      .put<WishlistItem>(this.registryUrl(`/${productId}/priority`), { priority })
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
        .put<WishlistItem>(this.registryUrl(`/${productId}/gift-note`), { giftNote })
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
      .put<WishlistItem>(this.registryUrl(`/${productId}/gift-category`), { giftCategory })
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
      .put<WishlistItem>(this.registryUrl(`/${productId}/stock-alert`), { notifyWhenAvailable })
      .pipe(
        tap((item) => {
          if (this.activeSession === session) this.upsert(item);
        }),
        catchError((error: unknown) => this.fail(error, 'Could not update the stock alert.')),
      );
  }

  getVariantStockAlert(productId: number, variantId: number): Observable<VariantStockAlertStatus> {
    return this.http.get<VariantStockAlertStatus>(
      `${this.apiUrl}/${productId}/variants/${variantId}/stock-alert`,
    );
  }

  setVariantStockAlert(
    productId: number,
    variantId: number,
    notifyWhenAvailable: boolean,
  ): Observable<VariantStockAlertStatus> {
    if (!this.currentSessionKey()) {
      return throwError(() => new Error('Sign in to manage variant stock alerts.'));
    }
    return this.http.put<VariantStockAlertStatus>(
      `${this.apiUrl}/${productId}/variants/${variantId}/stock-alert`,
      { notifyWhenAvailable },
    );
  }

  getVariantPriceDropAlert(
    productId: number,
    variantId: number,
  ): Observable<VariantPriceDropAlertStatus> {
    return this.http.get<VariantPriceDropAlertStatus>(
      `${this.apiUrl}/${productId}/variants/${variantId}/price-drop-alert`,
    );
  }

  setVariantPriceDropAlert(
    productId: number,
    variantId: number,
    notifyOnPriceDrop: boolean,
  ): Observable<VariantPriceDropAlertStatus> {
    if (!this.currentSessionKey()) {
      return throwError(() => new Error('Sign in to manage variant price-drop alerts.'));
    }
    return this.http.put<VariantPriceDropAlertStatus>(
      `${this.apiUrl}/${productId}/variants/${variantId}/price-drop-alert`,
      { notifyOnPriceDrop },
    );
  }

  setPriceDropAlert(productId: number, notifyOnPriceDrop: boolean): Observable<WishlistItem> {
    const session = this.currentSessionKey();
    if (!session) return throwError(() => new Error('Sign in to manage wishlist alerts.'));
    this.stopLoad();
    this.errorMessage.set(null);
    return this.http.put<WishlistItem>(
      this.registryUrl(`/${productId}/price-drop-alert`),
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
    return this.http.post<WishlistShareToken>(this.registryUrl('/share'), {}).pipe(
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
    return this.http.delete<void>(this.registryUrl('/share')).pipe(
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
    return this.http.put<WishlistShareStatus>(this.registryUrl('/share/event'), {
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
    return this.http.put<WishlistShareStatus>(this.registryUrl('/share/reminder-settings'), {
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
    return this.http.put<WishlistShareStatus>(this.registryUrl('/share/closed'), { closed }).pipe(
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
    this.invitationSubscription?.unsubscribe();
    this.collaboratorSubscription?.unsubscribe();
    this.activitySubscription?.unsubscribe();
    this.pendingInvitations.set([]);
    this.collaborators.set([]);
    this.activity.set([]);
    this.activityLoading.set(false);
    this.activityError.set(null);
    this.items.set([]);
    this.registries.set([]);
    this.selectedRegistryId.set(null);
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
    this.stopShareStatusLoad();
    this.loading.set(true);
    this.errorMessage.set(null);
    this.shareActive.set(false);
    this.shareToken.set(null);
    this.registryClosed.set(false);
    this.registryEventName.set(null);
    this.registryEventDate.set(null);
    this.registryEventNote.set(null);
    this.registryEventReminderEnabled.set(true);
    this.registryEventReminderDaysBefore.set(7);
    this.loadSubscription = this.http.get<WishlistRegistry[]>(`${this.apiUrl}/registries`).subscribe({
      next: (registries) => {
        if (generation !== this.requestGeneration || this.activeSession !== session) return;
        this.registries.set(registries);
        this.loadPendingInvitations(session);
        const selectedId = this.selectedRegistryId();
        const selectedExists = selectedId !== null
          && registries.some((registry) => registry.id === selectedId);
        const chosen = selectedExists
          ? selectedId
          : registries.find((registry) => registry.owner && registry.defaultRegistry)?.id
            ?? registries.find((registry) => registry.owner)?.id
            ?? registries[0]?.id
            ?? null;
        this.selectedRegistryId.set(chosen);
        this.loadCollaborators(session, chosen);
        this.loadWishlistForSession(session, generation);
      },
      error: (error: unknown) => {
        if (generation !== this.requestGeneration || this.activeSession !== session) return;
        this.errorMessage.set(this.getErrorMessage(error, 'Could not load your gift registries.'));
        this.loading.set(false);
      },
    });
  }

  private loadPendingInvitations(session: string): void {
    this.invitationSubscription?.unsubscribe();
    this.invitationSubscription = this.http
      .get<WishlistRegistryInvitation[]>(`${this.apiUrl}/collaborator-invitations`)
      .subscribe({
        next: (invitations) => {
          if (this.activeSession === session) this.pendingInvitations.set(invitations);
        },
        error: (error: unknown) => {
          if (this.activeSession === session) {
            this.errorMessage.set(
              this.getErrorMessage(error, 'Could not load registry invitations.'),
            );
          }
        },
      });
  }

  private loadCollaborators(session: string, registryId: number | null): void {
    this.collaboratorSubscription?.unsubscribe();
    this.collaborators.set([]);
    const registry = this.registries().find((item) => item.id === registryId);
    if (!registry?.owner) return;
    this.collaboratorSubscription = this.http
      .get<WishlistRegistryCollaborator[]>(
        `${this.apiUrl}/registries/${registry.id}/collaborators`,
      )
      .subscribe({
        next: (collaborators) => {
          if (this.activeSession === session && this.selectedRegistryId() === registry.id) {
            this.collaborators.set(collaborators);
          }
        },
        error: (error: unknown) => {
          if (this.activeSession === session) {
            this.errorMessage.set(
              this.getErrorMessage(error, 'Could not load registry co-managers.'),
            );
          }
        },
      });
  }

  private loadWishlistForSession(session: string, generation: number): void {
    this.loadSubscription = this.http.get<WishlistItem[]>(this.registryUrl('')).subscribe({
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
      .get<WishlistShareStatus>(this.registryUrl('/share'))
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

  private registryUrl(path: string): string {
    const url = `${this.apiUrl}${path}`;
    const registryId = this.selectedRegistryId();
    return registryId === null
      ? url
      : `${url}${url.includes('?') ? '&' : '?'}registryId=${registryId}`;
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
