import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from './auth/auth.service';
import { CartService } from './services/cart.service';
import { StoreCurrencyService } from './services/store-currency.service';
import { ProductComparisonService } from './catalog/product-comparison.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterLink, RouterOutlet],
  template: `
    <nav style="display:flex; flex-wrap:wrap; gap:16px; align-items:center; margin-bottom:16px;">
      <a routerLink="/">Catalog</a>
      <a routerLink="/checkout">Checkout ({{ cart.totalCount() }})</a>
      <a routerLink="/track-order">Track order</a>
      <a routerLink="/compare">Compare ({{ comparison.products().length }}/4)</a>
      <a routerLink="/addresses">Addresses</a>
      <a routerLink="/orders">Orders</a>
      @if (auth.isAuthenticated()) {
        <a routerLink="/account">Account</a>
        <a routerLink="/wishlist">Wishlist</a>
      }

      @if (auth.isAdmin()) {
        <a routerLink="/admin/orders">Admin Orders</a>
        <a routerLink="/admin/fulfillment">Picking &amp; Packing</a>
        <a routerLink="/admin/returns">Returns Queue</a>
        <a routerLink="/admin/reviews">Admin Reviews</a>
        <a routerLink="/admin/questions">Product Questions</a>
        <a routerLink="/admin/coupons">Admin Coupons</a>
        <a routerLink="/admin/inventory">Admin Inventory</a>
        <a routerLink="/admin/purchase-orders">Purchase Orders</a>
        <a routerLink="/admin/sales">Admin Sales</a>
        <a routerLink="/admin/notifications">Admin Notifications</a>
        <a routerLink="/admin/shipment-exceptions">Shipment Exceptions</a>
        <a routerLink="/admin/gift-registry">Gift Registry Settings</a>
      }

      @if (auth.isAuthenticated()) {
        <span style="margin-left:auto;">{{ auth.email() }} ({{ auth.role() }})</span>
        <button type="button" (click)="logout()">Logout</button>
      } @else {
        <a routerLink="/login" style="margin-left:auto;">Login</a>
        <a routerLink="/register">Register</a>
      }
    </nav>
    @if (currency.error()) {
      <p role="alert">{{ currency.error() }} <button type="button" (click)="currency.refresh()">Retry</button></p>
    }
    @if (cart.errorMessage()) {
      <p role="alert" style="color:#b91c1c;">
        {{ cart.errorMessage() }}
        @if (cart.syncFailed()) {
          <button type="button" (click)="cart.retrySync()">Retry cart sync</button>
          <button type="button" (click)="cart.discardGuestCart()">Discard guest items</button>
        }
      </p>
    }
    @if (cart.syncNotice()) {
      <p role="status">{{ cart.syncNotice() }}</p>
    }
    <main>
      <router-outlet />
    </main>
  `,
})
export class App {
  readonly cart = inject(CartService);
  readonly auth = inject(AuthService);
  readonly currency = inject(StoreCurrencyService);
  readonly comparison = inject(ProductComparisonService);
  private readonly router = inject(Router);

  logout(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}
