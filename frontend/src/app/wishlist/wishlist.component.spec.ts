import { of } from 'rxjs';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import {
  WishlistItem,
  WishlistRegistry,
  WishlistRegistryActivity,
} from '../models/wishlist.model';
import { StoreCurrencyService } from '../services/store-currency.service';
import { WishlistService } from '../services/wishlist.service';
import { WishlistComponent } from './wishlist.component';

describe('WishlistComponent', () => {
  it('shows progress by category and saves owner gift preferences', () => {
    const items = signal<WishlistItem[]>([
      {
        productId: 1,
        sku: 'GIFT-1',
        name: 'Gift',
        price: 20,
        stockQuantity: 4,
        notifyWhenAvailable: false,
        notifyOnPriceDrop: false,
        giftReserved: true,
        giftDesiredQuantity: 2,
        giftReservedQuantity: 1,
        giftPurchasedQuantity: 1,
        giftPurchasedElsewhereReports: [{
          id: 101,
          quantity: 1,
          reportedAt: '2026-12-24T00:00:00Z',
        }],
        giftThankYouEntries: [{
          id: 301,
          quantity: 1,
          thanked: false,
          note: null,
        }],
        giftRemainingQuantity: 0,
        priority: 'NORMAL',
        giftNote: null,
        giftCategory: null,
        addedAt: '2026-12-24T00:00:00Z',
      },
      {
        productId: 2,
        sku: 'GIFT-2',
        name: 'Kitchen gift',
        price: 30,
        stockQuantity: 4,
        notifyWhenAvailable: false,
        notifyOnPriceDrop: false,
        giftReserved: true,
        giftDesiredQuantity: 3,
        giftReservedQuantity: 2,
        giftPurchasedQuantity: 1,
        giftPurchasedElsewhereReports: [],
        giftRemainingQuantity: 0,
        priority: 'NORMAL',
        giftNote: null,
        giftCategory: 'Kitchen',
        addedAt: '2026-12-23T00:00:00Z',
      },
      {
        productId: 3,
        sku: 'GIFT-3',
        name: 'More kitchen gifts',
        price: 10,
        stockQuantity: 4,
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
        giftCategory: 'kitchen',
        addedAt: '2026-12-22T00:00:00Z',
      },
    ]);
    const setGiftNote = vi.fn((_productId: number, giftNote: string) =>
      of({ ...items()[0], giftNote }),
    );
    const setGiftCategory = vi.fn((_productId: number, giftCategory: string) =>
      of({ ...items()[0], giftCategory }),
    );
    const updateReminderSettings = vi.fn((enabled: boolean, daysBefore: number) => of({
      active: false,
      closed: false,
      eventName: null,
      eventDate: null,
      eventNote: null,
      eventReminderEnabled: enabled,
      eventReminderDaysBefore: daysBefore,
    }));
    const removePurchasedElsewhereReport = vi.fn(() => of({
      ...items()[0],
      giftPurchasedElsewhereReports: [],
    }));
    const updateGiftThankYou = vi.fn(() => of(items()[0]));
    const registries = signal<WishlistRegistry[]>([]);
    const selectedRegistryId = signal<number | null>(null);
    const activity = signal<WishlistRegistryActivity[]>([]);
    const loadActivity = vi.fn();
    TestBed.configureTestingModule({
      imports: [WishlistComponent],
      providers: [
        provideRouter([]),
        {
          provide: WishlistService,
          useValue: {
            items,
            registries,
            pendingInvitations: signal([]),
            collaborators: signal([]),
            selectedRegistryId,
            activity,
            activityLoading: signal(false),
            activityError: signal(null),
            loadActivity,
            errorMessage: signal(null),
            loading: signal(false),
            shareActive: signal(false),
            shareStatusLoading: signal(false),
            shareError: signal(null),
            registryClosed: signal(false),
            registryEventName: signal(null),
            registryEventDate: signal(null),
            registryEventNote: signal(null),
            registryEventReminderEnabled: signal(true),
            registryEventReminderDaysBefore: signal(7),
            shareToken: signal(null),
            setGiftNote,
            setGiftCategory,
            removePurchasedElsewhereReport,
            updateGiftThankYou,
            updateRegistryReminderSettings: updateReminderSettings,
          },
        },
        {
          provide: StoreCurrencyService,
          useValue: { currency: signal('USD') },
        },
      ],
    });

    const fixture = TestBed.createComponent(WishlistComponent);
    fixture.detectChanges();
    expect(fixture.componentInstance.registryProgress()).toEqual({
      desired: 6,
      purchased: 2,
      reserved: 3,
      unPurchased: 4,
      complete: false,
    });
    expect(fixture.componentInstance.categoryProgress()).toEqual([
      {
        key: 'category:kitchen',
        name: 'Kitchen',
        desired: 4,
        purchased: 1,
        reserved: 2,
        unPurchased: 3,
      },
      {
        key: 'uncategorized',
        name: 'Uncategorized',
        desired: 2,
        purchased: 1,
        reserved: 1,
        unPurchased: 1,
      },
    ]);
    expect(fixture.nativeElement.textContent).toContain('Purchased 1 of 4 desired gifts');
    expect(fixture.nativeElement.textContent).toContain('2 reserved and 3 not yet purchased');
    expect(fixture.nativeElement.textContent).toContain('Offline purchase reports (reporters are anonymous)');
    expect(fixture.componentInstance.thankYouProgress()).toEqual({ total: 1, thanked: 0 });
    expect(fixture.nativeElement.textContent).toContain('Awaiting thanks');
    expect(fixture.nativeElement.textContent).not.toContain('Back-in-stock alert');
    expect(fixture.nativeElement.textContent).not.toContain('Price-drop alert');

    fixture.nativeElement
      .querySelector('[aria-label="Remove offline purchase report 1 for Gift"]')
      .click();
    expect(removePurchasedElsewhereReport).toHaveBeenCalledWith(1, 101);
    const thankYouNote = fixture.nativeElement.querySelector(
      '[aria-label="Thank-you note for Gift, purchase 1"]',
    ) as HTMLTextAreaElement;
    thankYouNote.value = 'Thanks so much!';
    const markThankedButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Mark thanked'));
    markThankedButton?.click();
    expect(updateGiftThankYou).toHaveBeenCalledWith(1, 301, true, 'Thanks so much!');

    const needsThanksToggle = fixture.nativeElement.querySelector(
      '[aria-label="Show gifts awaiting thanks only"]',
    ) as HTMLInputElement;
    needsThanksToggle.checked = true;
    needsThanksToggle.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(fixture.componentInstance.displayedWishlistItems().map((item) => item.productId))
      .toEqual([1]);

    items.update((current) => current.map((item) => ({
      ...item,
      giftReservedQuantity: 0,
      giftPurchasedQuantity: item.giftDesiredQuantity,
    })));
    expect(fixture.componentInstance.registryProgress().complete).toBe(true);

    const noteInput = fixture.nativeElement.querySelector(
      '[aria-label="Gift preference for Gift"]',
    ) as HTMLTextAreaElement;
    noteInput.value = 'Blue, size M';
    const saveButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Save gift preference'));
    saveButton?.click();
    expect(setGiftNote).toHaveBeenCalledWith(1, 'Blue, size M');

    const categoryInput = fixture.nativeElement.querySelector(
      '[aria-label="Registry category for Gift"]',
    ) as HTMLInputElement;
    categoryInput.value = 'Kitchen';
    const categoryButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Save category'));
    categoryButton?.click();
    expect(setGiftCategory).toHaveBeenCalledWith(1, 'Kitchen');

    const reminderToggle = fixture.nativeElement.querySelector(
      '[aria-label="Enable event reminder email"]',
    ) as HTMLInputElement;
    reminderToggle.checked = false;
    const reminderTiming = fixture.nativeElement.querySelector(
      '[aria-label="Event reminder timing"]',
    ) as HTMLSelectElement;
    reminderTiming.value = '14';
    const reminderButton = [...fixture.nativeElement.querySelectorAll('button')]
      .find((button: HTMLButtonElement) => button.textContent?.includes('Save reminder settings'));
    reminderButton?.click();
    expect(updateReminderSettings).toHaveBeenCalledWith(false, 14);

    registries.set([{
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
    selectedRegistryId.set(7);
    activity.set([{
      id: 1,
      actorName: 'Co-manager',
      action: 'EVENT_DETAILS_UPDATED',
      summary: 'Updated registry event details.',
      occurredAt: '2026-12-24T00:00:00Z',
    }]);
    fixture.detectChanges();
    expect(loadActivity).toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Recent registry activity');
    expect(fixture.nativeElement.textContent).toContain('Co-manager');
    fixture.destroy();
  });
});
