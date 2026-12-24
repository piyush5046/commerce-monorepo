import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { WishlistService } from './wishlist.service';

describe('WishlistService', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: { token: () => 'wishlist-token', email: () => 'wishlist@example.com' },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads saved items and manages wishlist and stock-alert API state', () => {
    const wishlist = TestBed.inject(WishlistService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries`).flush([{
      id: 7,
      name: 'Default',
      defaultRegistry: true,
      owner: true,
      shareActive: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    }]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/collaborator-invitations`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/7/collaborators`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist?registryId=7`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/share?registryId=7`).flush({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });

    let savedName = '';
    wishlist.addProduct(12).subscribe((item) => (savedName = item.name));
    http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/wishlist/12?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 1,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(savedName).toBe('Restock item');
    expect(wishlist.isSaved(12)).toBe(true);

    wishlist.setStockAlert(12, true).subscribe();
    http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/stock-alert?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: false,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 1,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.isSubscribed(12)).toBe(true);

    let variantAlertActive: boolean | undefined;
    wishlist.getVariantStockAlert(12, 13).subscribe((status) => {
      variantAlertActive = status.notifyWhenAvailable;
    });
    http.expectOne({
      method: 'GET',
      url: `${environment.apiBaseUrl}/wishlist/12/variants/13/stock-alert`,
    }).flush({ variantId: 13, notifyWhenAvailable: false });
    expect(variantAlertActive).toBe(false);
    wishlist.setVariantStockAlert(12, 13, true).subscribe((status) => {
      variantAlertActive = status.notifyWhenAvailable;
    });
    const variantAlertRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/variants/13/stock-alert`,
    });
    expect(variantAlertRequest.request.body).toEqual({ notifyWhenAvailable: true });
    variantAlertRequest.flush({ variantId: 13, notifyWhenAvailable: true });
    expect(variantAlertActive).toBe(true);

    let variantPriceAlertActive: boolean | undefined;
    wishlist.getVariantPriceDropAlert(12, 13).subscribe((status) => {
      variantPriceAlertActive = status.notifyOnPriceDrop;
    });
    http.expectOne({
      method: 'GET',
      url: `${environment.apiBaseUrl}/wishlist/12/variants/13/price-drop-alert`,
    }).flush({ variantId: 13, notifyOnPriceDrop: false });
    expect(variantPriceAlertActive).toBe(false);
    wishlist.setVariantPriceDropAlert(12, 13, true).subscribe((status) => {
      variantPriceAlertActive = status.notifyOnPriceDrop;
    });
    const variantPriceAlertRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/variants/13/price-drop-alert`,
    });
    expect(variantPriceAlertRequest.request.body).toEqual({ notifyOnPriceDrop: true });
    variantPriceAlertRequest.flush({ variantId: 13, notifyOnPriceDrop: true });
    expect(variantPriceAlertActive).toBe(true);

    wishlist.setPriceDropAlert(12, true).subscribe();
    http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/price-drop-alert?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 1,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.isPriceDropSubscribed(12)).toBe(true);

    wishlist.setGiftQuantity(12, 3).subscribe();
    http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/gift-quantity?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.items()[0].giftDesiredQuantity).toBe(3);

    wishlist.setPriority(12, 'HIGH').subscribe();
    const priorityRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/priority?registryId=7`,
    });
    expect(priorityRequest.request.body).toEqual({ priority: 'HIGH' });
    priorityRequest.flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      priority: 'HIGH',
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.items()[0].priority).toBe('HIGH');

    wishlist.setGiftNote(12, 'Blue, size M').subscribe();
    const giftNoteRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/gift-note?registryId=7`,
    });
    expect(giftNoteRequest.request.body).toEqual({ giftNote: 'Blue, size M' });
    giftNoteRequest.flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      priority: 'HIGH',
      giftNote: 'Blue, size M',
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.items()[0].giftNote).toBe('Blue, size M');

    wishlist.setGiftCategory(12, 'Kitchen').subscribe();
    const categoryRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/gift-category?registryId=7`,
    });
    expect(categoryRequest.request.body).toEqual({ giftCategory: 'Kitchen' });
    categoryRequest.flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: true,
      notifyOnPriceDrop: true,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      priority: 'HIGH',
      giftNote: 'Blue, size M',
      giftCategory: 'Kitchen',
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.items()[0].giftCategory).toBe('Kitchen');

    wishlist.updateRegistryEvent('Wedding', '2027-06-05', 'Please celebrate with us.').subscribe();
    const eventRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/share/event?registryId=7`,
    });
    expect(eventRequest.request.body).toEqual({
      eventName: 'Wedding',
      eventDate: '2027-06-05',
      eventNote: 'Please celebrate with us.',
    });
    eventRequest.flush({
      active: false,
      closed: false,
      eventName: 'Wedding',
      eventDate: '2027-06-05',
      eventNote: 'Please celebrate with us.',
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });
    expect(wishlist.registryEventName()).toBe('Wedding');
    expect(wishlist.registryEventDate()).toBe('2027-06-05');

    wishlist.updateRegistryReminderSettings(false, 14).subscribe();
    const reminderSettingsRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/share/reminder-settings?registryId=7`,
    });
    expect(reminderSettingsRequest.request.body).toEqual({ enabled: false, daysBefore: 14 });
    reminderSettingsRequest.flush({
      active: false,
      closed: false,
      eventName: 'Wedding',
      eventDate: '2027-06-05',
      eventNote: 'Please celebrate with us.',
      eventReminderEnabled: false,
      eventReminderDaysBefore: 14,
    });
    expect(wishlist.registryEventReminderEnabled()).toBe(false);
    expect(wishlist.registryEventReminderDaysBefore()).toBe(14);

    let updatedRegistryStatus = false;
    wishlist.setRegistryClosed(true).subscribe((status) => {
      updatedRegistryStatus = status.closed;
    });
    const closureRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/share/closed?registryId=7`,
    });
    expect(closureRequest.request.body).toEqual({ closed: true });
    closureRequest.flush({
      active: false,
      closed: true,
      eventName: 'Wedding',
      eventDate: '2027-06-05',
      eventNote: 'Please celebrate with us.',
      eventReminderEnabled: false,
      eventReminderDaysBefore: 14,
    });
    expect(updatedRegistryStatus).toBe(true);
    expect(wishlist.registryClosed()).toBe(true);

    let shareToken = '';
    wishlist.createShareLink().subscribe((response) => (shareToken = response.token));
    http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/wishlist/share?registryId=7`,
    }).flush({ token: 'share-token' });
    expect(shareToken).toBe('share-token');
    expect(wishlist.shareActive()).toBe(true);
    expect(wishlist.shareToken()).toBe('share-token');

    let sharedItemName = '';
    let sharedItemGiftNote: string | null = null;
    let sharedItemGiftCategory: string | null = null;
    let sharedEventName: string | null = null;
    let sharedRegistryClosed = false;
    wishlist.getSharedWishlist(shareToken).subscribe((response) => {
      sharedItemName = response.items[0].name;
      sharedItemGiftNote = response.items[0].giftNote;
      sharedItemGiftCategory = response.items[0].giftCategory;
      sharedEventName = response.eventName;
      sharedRegistryClosed = response.closed;
    });
    http.expectOne(`${environment.apiBaseUrl}/shared-wishlists/share-token`).flush({
      items: [{
        productId: 12,
        sku: 'RESTOCK-12',
        name: 'Restock item',
        price: 25,
        stockQuantity: 0,
        totalStock: 0,
        hasVariants: false,
        imageUrl: null,
        giftReserved: false,
        giftDesiredQuantity: 3,
        giftReservedQuantity: 0,
        giftPurchasedQuantity: 0,
        giftRemainingQuantity: 3,
        priority: 'HIGH',
        giftNote: 'Blue, size M',
        giftCategory: 'Kitchen',
      }],
      closed: true,
      eventName: 'Wedding',
      eventDate: '2027-06-05',
      eventNote: 'Please celebrate with us.',
      eventReminderEnabled: false,
      eventReminderDaysBefore: 14,
    });
    expect(sharedItemName).toBe('Restock item');
    expect(sharedItemGiftNote).toBe('Blue, size M');
    expect(sharedItemGiftCategory).toBe('Kitchen');
    expect(sharedEventName).toBe('Wedding');
    expect(sharedRegistryClosed).toBe(true);

    let reservationToken = '';
    let reservationExpiry = '';
    wishlist.reserveGift(shareToken, 12, 2).subscribe((response) => {
      reservationToken = response.token;
      reservationExpiry = response.expiresAt ?? '';
    });
    const reservationRequest = http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/shared-wishlists/share-token/products/12/reservation`,
    });
    expect(reservationRequest.request.body).toEqual({ quantity: 2 });
    reservationRequest.flush({
      token: 'reservation-token',
      quantity: 2,
      expiresAt: '2026-12-25T12:00:00Z',
    });
    expect(reservationToken).toBe('reservation-token');
    expect(reservationExpiry).toBe('2026-12-25T12:00:00Z');

    wishlist.getGiftReservationStatus(reservationToken).subscribe((status) => {
      expect(status.available).toBe(true);
    });
    http.expectOne(
      `${environment.apiBaseUrl}/shared-wishlists/reservations/reservation-token`,
    ).flush({
      expiresAt: '2026-12-25T12:00:00Z',
      available: true,
      expired: false,
    });

    wishlist.cancelGiftReservation(reservationToken).subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/shared-wishlists/reservations/reservation-token`,
    }).flush(null);

    wishlist.clearGiftReservation(12).subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/wishlist/12/gift-reservation?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });

    wishlist.removePurchasedElsewhereReport(12, 101).subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/wishlist/12/purchased-elsewhere/101?registryId=7`,
    }).flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      giftReserved: false,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 3,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });

    wishlist.updateGiftThankYou(12, 301, true, 'Thanks for the thoughtful gift!').subscribe();
    const thankYouRequest = http.expectOne({
      method: 'PUT',
      url: `${environment.apiBaseUrl}/wishlist/12/gift-thank-you/301?registryId=7`,
    });
    expect(thankYouRequest.request.body).toEqual({
      thanked: true,
      note: 'Thanks for the thoughtful gift!',
    });
    thankYouRequest.flush({
      productId: 12,
      sku: 'RESTOCK-12',
      name: 'Restock item',
      price: 25,
      stockQuantity: 0,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      giftReserved: true,
      giftDesiredQuantity: 3,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 1,
      giftPurchasedElsewhereReports: [],
      giftThankYouEntries: [{
        id: 301,
        quantity: 1,
        thanked: true,
        note: 'Thanks for the thoughtful gift!',
      }],
      giftRemainingQuantity: 2,
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-21T00:00:00Z',
    });
    expect(wishlist.items()[0].giftThankYouEntries?.[0].thanked).toBe(true);

    wishlist.revokeShareLink().subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/wishlist/share?registryId=7`,
    }).flush(null);
    expect(wishlist.shareActive()).toBe(false);
    expect(wishlist.shareToken()).toBeNull();

    wishlist.removeProduct(12).subscribe();
    http.expectOne({
      method: 'DELETE',
      url: `${environment.apiBaseUrl}/wishlist/12?registryId=7`,
    }).flush(null);
    expect(wishlist.items()).toEqual([]);
  });

  it('switches registries and scopes subsequent wishlist requests to the selection', () => {
    const wishlist = TestBed.inject(WishlistService);
    TestBed.flushEffects();
    const registries = [
      {
        id: 7,
        name: 'Default',
        defaultRegistry: true,
        owner: true,
        shareActive: false,
        closed: false,
        eventName: null,
        eventDate: null,
        eventNote: null,
        eventReminderEnabled: true,
        eventReminderDaysBefore: 7,
      },
      {
        id: 8,
        name: 'Birthday',
        defaultRegistry: false,
        owner: true,
        shareActive: false,
        closed: false,
        eventName: null,
        eventDate: null,
        eventNote: null,
        eventReminderEnabled: true,
        eventReminderDaysBefore: 7,
      },
    ];
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries`).flush(registries);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/collaborator-invitations`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/7/collaborators`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist?registryId=7`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/share?registryId=7`).flush({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });

    wishlist.selectRegistry(8);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries`).flush(registries);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/collaborator-invitations`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/8/collaborators`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist?registryId=8`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/share?registryId=8`).flush({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });
    expect(wishlist.selectedRegistryId()).toBe(8);

    wishlist.addProduct(12).subscribe();
    http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/wishlist/12?registryId=8`,
    }).flush({
      productId: 12,
      sku: 'BIRTHDAY-12',
      name: 'Birthday item',
      price: 25,
      stockQuantity: 1,
      notifyWhenAvailable: false,
      notifyOnPriceDrop: false,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftPurchasedElsewhereReports: [],
      giftRemainingQuantity: 1,
      priority: 'NORMAL',
      giftNote: null,
      giftCategory: null,
      addedAt: '2026-12-24T00:00:00Z',
    });
  });

  it('invites a co-manager to the selected registry and adds the pending invitation', () => {
    const wishlist = TestBed.inject(WishlistService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries`).flush([{
      id: 7,
      name: 'Birthday',
      defaultRegistry: true,
      owner: true,
      shareActive: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    }]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/collaborator-invitations`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/7/collaborators`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist?registryId=7`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/share?registryId=7`).flush({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });

    wishlist.inviteCollaborator('friend@example.com').subscribe();
    http.expectOne({
      method: 'POST',
      url: `${environment.apiBaseUrl}/wishlist/registries/7/collaborators`,
    }).flush({
      userId: 19,
      email: 'friend@example.com',
      displayName: 'Friend',
      status: 'PENDING',
      invitedAt: '2026-12-24T00:00:00Z',
      acceptedAt: null,
    });
    expect(wishlist.collaborators()).toHaveLength(1);
    expect(wishlist.collaborators()[0].status).toBe('PENDING');
  });

  it('loads private activity for the selected registry', () => {
    const wishlist = TestBed.inject(WishlistService);
    TestBed.flushEffects();
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries`).flush([{
      id: 7,
      name: 'Birthday',
      defaultRegistry: true,
      owner: true,
      shareActive: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    }]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/collaborator-invitations`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/7/collaborators`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist?registryId=7`).flush([]);
    http.expectOne(`${environment.apiBaseUrl}/wishlist/share?registryId=7`).flush({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: true,
      eventReminderDaysBefore: 7,
    });

    wishlist.loadActivity();
    http.expectOne(`${environment.apiBaseUrl}/wishlist/registries/7/activity`).flush([{
      id: 4,
      actorName: 'Owner',
      action: 'ITEM_ADDED',
      summary: 'Added a gift to the registry.',
      occurredAt: '2026-12-24T00:00:00Z',
    }]);
    expect(wishlist.activity()).toHaveLength(1);
    expect(wishlist.activity()[0].actorName).toBe('Owner');
  });
});
