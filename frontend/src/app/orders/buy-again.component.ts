import { Component, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { BuyAgainPreview } from '../models/order.model';
import { CartService } from '../services/cart.service';
import { MoneyPipe } from '../services/money.pipe';
import { StoreCurrencyService } from '../services/store-currency.service';

@Component({
  selector: 'app-buy-again',
  standalone: true,
  imports: [MoneyPipe, RouterLink],
  template: `
    <button type="button" (click)="open()" [disabled]="loading() || saving()">
      {{ loading() ? 'Checking availability...' : 'Buy again' }}
    </button>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (success()) {
      <p role="status">Selected items added. <a routerLink="/checkout">Review cart</a></p>
    }
    @if (preview(); as review) {
      <section [attr.aria-label]="'Buy again for order ' + orderId()">
        <p>Review current prices and stock. Items are added to your cart; no order is placed.</p>
        @if (review.originalCurrency !== currency.currency()) {
          <p>Original currency differs or is unknown; prices cannot be directly compared.</p>
        }
        <ul>
          @for (item of review.items; track item.orderItemId) {
            <li>
              <label>
                <input type="checkbox" [checked]="selected().includes(item.orderItemId)"
                  [disabled]="!item.available || saving()"
                  (change)="select(item.orderItemId, $event)" />
                {{ item.name }} ({{ item.sku }})
                @if (item.size) { Size: {{ item.size }} }
                @if (item.color) { Color: {{ item.color }} }
                × {{ item.quantity }}
              </label>
              <br />Original: {{ item.originalPrice | money:review.originalCurrency }}
              · Current: {{ item.currentPrice | money:currency.currency() }}
              @if (review.originalCurrency === currency.currency() && review.originalCurrency
                && item.originalPrice !== item.currentPrice) { <strong>Price changed</strong> }
              <br />In cart: {{ item.inCart }} · Available stock: {{ item.availableStock }}
              @if (!item.available) { <strong>Not enough stock for the original quantity.</strong> }
            </li>
          }
        </ul>
        <button type="button" (click)="add()" [disabled]="!selected().length || saving() || !currency.currency()">
          {{ saving() ? 'Adding...' : 'Add selected to cart' }}
        </button>
        <button type="button" (click)="close()" [disabled]="saving()">Cancel</button>
      </section>
    }
  `,
})
export class BuyAgainComponent {
  readonly orderId = input.required<number>();
  private readonly cart = inject(CartService);
  private readonly destroyRef = inject(DestroyRef);
  readonly currency = inject(StoreCurrencyService);
  readonly preview = signal<BuyAgainPreview | null>(null);
  readonly selected = signal<number[]>([]);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly success = signal(false);

  open(): void {
    if (this.loading() || this.saving()) return;
    this.error.set(null);
    this.success.set(false);
    this.preview.set(null);
    this.loading.set(true);
    this.cart.previewBuyAgain(this.orderId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: review => {
        this.loading.set(false);
        this.preview.set(review);
        this.selected.set(review.items.filter(item => item.available).map(item => item.orderItemId));
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Could not check availability. Please retry.');
      },
    });
  }

  select(id: number, event: Event): void {
    if (!(event.target instanceof HTMLInputElement)) return;
    this.selected.update(ids => event.target instanceof HTMLInputElement && event.target.checked
      ? [...ids, id] : ids.filter(value => value !== id));
  }

  close(): void {
    this.preview.set(null);
    this.selected.set([]);
  }

  add(): void {
    const review = this.preview();
    if (!review || !this.selected().length || this.saving() || !this.currency.currency()) return;
    this.saving.set(true);
    this.error.set(null);
    this.cart.buyAgain(this.orderId(), review, this.selected()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.saving.set(false);
        this.close();
        this.success.set(true);
      },
      error: () => {
        this.saving.set(false);
        this.close();
        this.error.set('Could not add items. The cart, price or stock may have changed; check the cart and review again.');
      },
    });
  }
}
