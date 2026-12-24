import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { SharedWishlistResponse } from '../models/wishlist.model';
import { CartService } from '../services/cart.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';
import { StoreCurrencyService } from '../services/store-currency.service';
import { WishlistService } from '../services/wishlist.service';
import { SharedWishlistComponent } from './shared-wishlist.component';

const RESERVATION_KEY = 'commerce_gift_reservation_v1_shared-token_12_claim-token';
const PURCHASED_ELSEWHERE_KEY =
  'commerce_gift_purchased_elsewhere_v1_shared-token_13_purchase-token';

describe('SharedWishlistComponent reservation expiry', () => {
  beforeEach(() => sessionStorage.clear());

  it('shows the expiry time for a saved reservation', () => {
    const expiresAt = new Date(Date.now() + 60_000).toISOString();
    sessionStorage.setItem(RESERVATION_KEY, JSON.stringify({ quantity: 1, expiresAt }));
    const fixture = createFixture();

    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Priority: Normal');
    expect(fixture.nativeElement.textContent).toContain('Gift preference: Choose blue.');
    expect(fixture.nativeElement.textContent).toContain('Category: Home');
    expect(fixture.nativeElement.textContent).toContain('Reservation expires');
    expect(fixture.componentInstance.reservationClaims()[12][0].expiresAt).toBe(expiresAt);
    fixture.destroy();
  });

  it('resolves expiry for reservations saved before expiry details were stored', () => {
    const expiresAt = new Date(Date.now() + 60_000).toISOString();
    sessionStorage.setItem(RESERVATION_KEY, '1');
    const fixture = createFixture(expiresAt);

    fixture.detectChanges();

    expect(fixture.componentInstance.reservationClaims()[12][0].expiresAt).toBe(expiresAt);
    expect(JSON.parse(sessionStorage.getItem(RESERVATION_KEY) ?? '{}').expiresAt).toBe(expiresAt);
    fixture.destroy();
  });

  it('removes expired saved claims from the controls and checkout state', () => {
    sessionStorage.setItem(
      RESERVATION_KEY,
      JSON.stringify({ quantity: 1, expiresAt: new Date(Date.now() - 1_000).toISOString() }),
    );
    const fixture = createFixture();
    const checkout = TestBed.inject(GiftRegistryCheckoutService);

    fixture.detectChanges();

    expect(fixture.componentInstance.reservationClaims()[12]).toBeUndefined();
    expect(fixture.componentInstance.expiredReservationCounts()[12]).toBe(1);
    expect(sessionStorage.getItem(RESERVATION_KEY)).toBeNull();
    expect(checkout.removeClaim).toHaveBeenCalledWith('claim-token');
    expect(checkout.clearStagedClaims).toHaveBeenCalledWith(12, [
      expect.objectContaining({ token: 'claim-token' }),
    ]);
    expect(fixture.nativeElement.textContent).toContain('expired and have been released');
    fixture.destroy();
  });

  it('sorts shared gifts by priority without changing the source order', () => {
    const fixture = createFixture();
    fixture.detectChanges();

    const sort = fixture.nativeElement.querySelector(
      '[aria-label="Sort registry gifts"]',
    ) as HTMLSelectElement;
    sort.value = 'priority';
    sort.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    const giftNames = [...fixture.nativeElement.querySelectorAll('ul > li h3')]
      .map((heading: HTMLHeadingElement) => heading.textContent?.trim());
    expect(giftNames).toEqual(['High priority gift', 'Registry gift', 'Low priority gift']);
    expect(fixture.componentInstance.items().map((item) => item.name)).toEqual([
      'Registry gift',
      'High priority gift',
      'Low priority gift',
    ]);
    fixture.destroy();
  });

  it('filters out gifts with no remaining quantity', () => {
    const fixture = createFixture();
    fixture.detectChanges();

    const filter = fixture.nativeElement.querySelector(
      '[aria-label="Show only gifts still needed"]',
    ) as HTMLInputElement;
    filter.checked = true;
    filter.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    const giftNames = [...fixture.nativeElement.querySelectorAll('ul > li h3')]
      .map((heading: HTMLHeadingElement) => heading.textContent?.trim());
    expect(giftNames).toEqual(['High priority gift', 'Low priority gift']);
    fixture.destroy();
  });

  it('filters shared gifts by category', () => {
    const fixture = createFixture();
    fixture.detectChanges();

    const filter = fixture.nativeElement.querySelector(
      '[aria-label="Filter registry by category"]',
    ) as HTMLSelectElement;
    filter.value = 'Kitchen';
    filter.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    const giftNames = [...fixture.nativeElement.querySelectorAll('ul > li h3')]
      .map((heading: HTMLHeadingElement) => heading.textContent?.trim());
    expect(giftNames).toEqual(['High priority gift']);
    expect(fixture.nativeElement.textContent).toContain('Category: Kitchen');
    fixture.destroy();
  });

  it('shows privacy-safe progress grouped by category regardless of category casing', () => {
    const fixture = createFixture();
    fixture.detectChanges();

    fixture.componentInstance.items.update((items) => items.map((item) => {
      if (item.productId === 12) {
        return { ...item, giftCategory: ' ' };
      }
      if (item.productId === 14) {
        return {
          ...item,
          giftCategory: 'kitchen',
          giftPurchasedQuantity: 1,
          giftRemainingQuantity: 0,
        };
      }
      return item;
    }));
    fixture.detectChanges();

    expect(fixture.componentInstance.categoryProgress()).toEqual([
      {
        key: 'category:kitchen',
        name: 'Kitchen',
        desired: 2,
        purchased: 1,
        reserved: 0,
        remaining: 1,
      },
      {
        key: 'uncategorized',
        name: 'Uncategorized',
        desired: 1,
        purchased: 0,
        reserved: 1,
        remaining: 0,
      },
    ]);
    expect(fixture.nativeElement.textContent).toContain(
      'Purchased 1, reserved 0, and 1 still needed of 2 desired gifts.',
    );
    expect(fixture.nativeElement.textContent).not.toContain('Buyer:');
    fixture.destroy();
  });

  it('lets guests report and undo a purchase made elsewhere', () => {
    const fixture = createFixture();
    const wishlist = TestBed.inject(WishlistService);
    fixture.detectChanges();

    const markButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) =>
        button.textContent?.includes('Mark as purchased elsewhere'));
    markButton?.click();
    fixture.detectChanges();

    expect(wishlist.markGiftPurchasedElsewhere).toHaveBeenCalledWith('shared-token', 13, 1);
    expect(fixture.componentInstance.purchasedElsewhereClaims()[13]).toEqual([
      { token: 'purchase-token', quantity: 1 },
    ]);
    expect(sessionStorage.getItem(PURCHASED_ELSEWHERE_KEY)).toBe('1');

    const undoButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) =>
        button.textContent?.includes('Undo purchased-elsewhere report'));
    undoButton?.click();
    fixture.detectChanges();

    expect(wishlist.cancelGiftPurchasedElsewhere).toHaveBeenCalledWith('purchase-token');
    expect(fixture.componentInstance.purchasedElsewhereClaims()[13]).toBeUndefined();
    expect(sessionStorage.getItem(PURCHASED_ELSEWHERE_KEY)).toBeNull();
    fixture.destroy();
  });
});

function createFixture(expiresAt = new Date(Date.now() + 60_000).toISOString()) {
  const response: SharedWishlistResponse = {
    items: [{
      productId: 12,
      sku: 'GIFT-12',
      name: 'Registry gift',
      price: 20,
      stockQuantity: 2,
      totalStock: 2,
      hasVariants: false,
      imageUrl: null,
      giftReserved: true,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 1,
      giftPurchasedQuantity: 0,
      giftRemainingQuantity: 0,
      priority: 'NORMAL',
      giftNote: 'Choose blue.',
      giftCategory: 'Home',
    }, {
      productId: 13,
      sku: 'GIFT-13',
      name: 'High priority gift',
      price: 30,
      stockQuantity: 2,
      totalStock: 2,
      hasVariants: false,
      imageUrl: null,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftRemainingQuantity: 1,
      priority: 'HIGH',
      giftNote: null,
      giftCategory: 'Kitchen',
    }, {
      productId: 14,
      sku: 'GIFT-14',
      name: 'Low priority gift',
      price: 15,
      stockQuantity: 2,
      totalStock: 2,
      hasVariants: false,
      imageUrl: null,
      giftReserved: false,
      giftDesiredQuantity: 1,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 0,
      giftRemainingQuantity: 1,
      priority: 'LOW',
      giftNote: null,
      giftCategory: 'Decor',
    }],
    closed: false,
    eventName: null,
    eventDate: null,
    eventNote: null,
  };
  TestBed.configureTestingModule({
    imports: [SharedWishlistComponent],
    providers: [
      provideRouter([]),
      {
        provide: ActivatedRoute,
        useValue: {
          paramMap: of(convertToParamMap({ token: 'shared-token' })),
          snapshot: { paramMap: convertToParamMap({ token: 'shared-token' }) },
        },
      },
      {
        provide: WishlistService,
        useValue: {
          getSharedWishlist: vi.fn(() => of(response)),
          getGiftReservationStatus: vi.fn(() => of({ expiresAt, available: true, expired: false })),
          markGiftPurchasedElsewhere: vi.fn(() => of({ token: 'purchase-token', quantity: 1 })),
          cancelGiftPurchasedElsewhere: vi.fn(() => of(undefined)),
        },
      },
      {
        provide: CartService,
        useValue: {
          loading: signal(false),
          syncing: signal(false),
          updating: signal(false),
          addProduct: vi.fn(),
        },
      },
      {
        provide: GiftRegistryCheckoutService,
        useValue: {
          queueClaim: vi.fn(),
          stageClaim: vi.fn(),
          removeClaim: vi.fn(),
          clearStagedClaims: vi.fn(),
        },
      },
      { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
    ],
  });
  return TestBed.createComponent(SharedWishlistComponent);
}
