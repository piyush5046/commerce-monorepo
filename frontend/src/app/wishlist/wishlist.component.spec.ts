import { of } from 'rxjs';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WishlistItem } from '../models/wishlist.model';
import { StoreCurrencyService } from '../services/store-currency.service';
import { WishlistService } from '../services/wishlist.service';
import { WishlistComponent } from './wishlist.component';

describe('WishlistComponent', () => {
  it('counts purchased gifts and saves owner gift preferences', () => {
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
        giftRemainingQuantity: 0,
        priority: 'NORMAL',
        giftNote: null,
        giftCategory: null,
        addedAt: '2026-12-24T00:00:00Z',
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
    TestBed.configureTestingModule({
      imports: [WishlistComponent],
      providers: [
        provideRouter([]),
        {
          provide: WishlistService,
          useValue: {
            items,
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
            setGiftNote,
            setGiftCategory,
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
      desired: 2,
      purchased: 1,
      reserved: 1,
      unPurchased: 1,
      complete: false,
    });

    items.update((current) => [{
      ...current[0],
      giftReservedQuantity: 0,
      giftPurchasedQuantity: 2,
    }]);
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
    fixture.destroy();
  });
});
