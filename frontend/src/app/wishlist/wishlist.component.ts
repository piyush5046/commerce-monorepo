import { MoneyPipe } from '../services/money.pipe';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { WishlistService } from '../services/wishlist.service';

@Component({
  selector: 'app-wishlist',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <h2>Wishlist</h2>
    @if (wishlist.errorMessage()) {
      <p role="alert" style="color:#b91c1c;">{{ wishlist.errorMessage() }}</p>
    }
    @if (wishlist.loading()) {
      <p>Loading wishlist...</p>
    } @else {
      <table border="1" cellpadding="8">
        <thead>
          <tr>
            <th>Product</th>
            <th>Price</th>
            <th>Availability</th>
            <th>Back-in-stock alert</th>
            <th>Price-drop alert</th>
            <th>Gift registry</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          @for (item of wishlist.items(); track item.productId) {
            <tr>
              <td>{{ item.name }} ({{ item.sku }})</td>
              <td>{{ item.price | money }}</td>
              <td>
                @if (item.stockQuantity > 0) {
                  In stock ({{ item.stockQuantity }})
                } @else {
                  Out of stock
                }
              </td>
              <td>
                @if (item.stockQuantity === 0) {
                  <button
                    type="button"
                    [disabled]="pendingProductId() === item.productId"
                    (click)="toggleAlert(item.productId, item.notifyWhenAvailable)"
                  >
                    {{
                      pendingProductId() === item.productId
                        ? 'Saving...'
                        : item.notifyWhenAvailable
                          ? 'Cancel alert'
                          : 'Notify me'
                    }}
                  </button>
                } @else {
                  Not needed
                }
              </td>
              <td>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="togglePriceDropAlert(item.productId, item.notifyOnPriceDrop)"
                >
                  {{
                    pendingProductId() === item.productId
                      ? 'Saving...'
                      : item.notifyOnPriceDrop
                        ? 'Cancel price alert'
                        : 'Notify on price drop'
                  }}
                </button>
                <small>Tracks the default price. Re-arming uses the current price.</small>
              </td>
              <td>
                Reserved {{ item.giftReservedQuantity }} · Purchased {{ item.giftPurchasedQuantity }}
                of {{ item.giftDesiredQuantity }}
                <label>
                  Desired gifts
                  <input
                    #desiredGiftQuantity
                    type="number"
                    min="1"
                    [value]="item.giftDesiredQuantity"
                    aria-label="Desired gift quantity"
                  />
                </label>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="setGiftQuantity(item.productId, desiredGiftQuantity.valueAsNumber)"
                >
                  Set quantity
                </button>
                @if (item.giftReserved) {
                  <button
                    type="button"
                    [disabled]="pendingProductId() === item.productId"
                    (click)="clearGiftReservation(item.productId)"
                  >
                    Clear reservation
                  </button>
                } @else {
                  Not reserved
                }
              </td>
              <td>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="remove(item.productId)"
                >
                  Remove
                </button>
              </td>
            </tr>
          } @empty {
            <tr>
              <td colspan="7">Your wishlist is empty. <a routerLink="/">Browse products</a></td>
            </tr>
          }
        </tbody>
      </table>
    }
    <section aria-label="Share wishlist">
      <h3>Share your wishlist</h3>
      <p>Anyone with the link can view the current products and prices. Your account details stay private.</p>
      <fieldset>
        <legend>Gift registry event details</legend>
        <p>These optional details appear on the shared wishlist.</p>
        <label>
          Occasion
          <input
            #registryEventName
            type="text"
            maxlength="120"
            [value]="wishlist.registryEventName() ?? ''"
          />
        </label>
        <label>
          Event date
          <input
            #registryEventDate
            type="date"
            [value]="wishlist.registryEventDate() ?? ''"
          />
        </label>
        <label>
          Note
          <textarea
            #registryEventNote
            maxlength="500"
            [value]="wishlist.registryEventNote() ?? ''"
          ></textarea>
        </label>
        <button
          type="button"
          [disabled]="eventPending()"
          (click)="saveRegistryEvent(
            registryEventName.value,
            registryEventDate.value,
            registryEventNote.value
          )"
        >
          {{ eventPending() ? 'Saving event...' : 'Save event details' }}
        </button>
      </fieldset>
      @if (wishlist.shareError()) {
        <p role="alert">{{ wishlist.shareError() }}</p>
      }
      @if (wishlist.shareActive() && !shareUrl()) {
        <p>An active link exists, but it cannot be recovered here. Create a new link to replace it.</p>
      }
      @if (shareUrl(); as url) {
        <label>
          Share link
          <input type="url" readonly [value]="url" aria-label="Wishlist share link" />
        </label>
      }
      <button
        type="button"
        [disabled]="sharePending() || wishlist.loading() || wishlist.items().length === 0"
        (click)="createShareLink()"
      >
        {{
          sharePending()
            ? 'Creating link...'
            : wishlist.shareActive()
              ? 'Create a new link'
              : 'Create share link'
        }}
      </button>
      @if (wishlist.shareActive()) {
        <button type="button" [disabled]="sharePending()" (click)="revokeShareLink()">
          Revoke link
        </button>
      }
    </section>
  `,
})
export class WishlistComponent {
  readonly wishlist = inject(WishlistService);
  readonly pendingProductId = signal<number | null>(null);
  readonly sharePending = signal(false);
  readonly eventPending = signal(false);
  readonly shareUrl = signal<string | null>(null);

  toggleAlert(productId: number, currentlyEnabled: boolean): void {
    this.pendingProductId.set(productId);
    this.wishlist.setStockAlert(productId, !currentlyEnabled).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  togglePriceDropAlert(productId: number, currentlyEnabled: boolean): void {
    this.pendingProductId.set(productId);
    this.wishlist.setPriceDropAlert(productId, !currentlyEnabled).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  remove(productId: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.removeProduct(productId).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  createShareLink(): void {
    this.sharePending.set(true);
    this.wishlist.createShareLink().subscribe({
      next: ({ token }) => {
        this.shareUrl.set(
          `${window.location.origin}/wishlist/shared/${encodeURIComponent(token)}`,
        );
        this.sharePending.set(false);
      },
      error: () => this.sharePending.set(false),
    });
  }

  revokeShareLink(): void {
    this.sharePending.set(true);
    this.wishlist.revokeShareLink().subscribe({
      next: () => {
        this.shareUrl.set(null);
        this.sharePending.set(false);
      },
      error: () => this.sharePending.set(false),
    });
  }

  clearGiftReservation(productId: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.clearGiftReservation(productId).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  setGiftQuantity(productId: number, desiredQuantity: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.setGiftQuantity(productId, desiredQuantity).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  saveRegistryEvent(eventName: string, eventDate: string, eventNote: string): void {
    this.eventPending.set(true);
    this.wishlist.updateRegistryEvent(eventName, eventDate, eventNote).subscribe({
      next: () => this.eventPending.set(false),
      error: () => this.eventPending.set(false),
    });
  }
}
