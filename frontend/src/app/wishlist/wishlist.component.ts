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
              <td colspan="6">Your wishlist is empty. <a routerLink="/">Browse products</a></td>
            </tr>
          }
        </tbody>
      </table>
    }
  `,
})
export class WishlistComponent {
  readonly wishlist = inject(WishlistService);
  readonly pendingProductId = signal<number | null>(null);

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
}
