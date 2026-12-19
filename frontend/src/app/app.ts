import { Component, inject } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { CartService } from './services/cart.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterLink, RouterOutlet],
  template: `
    <nav style="display:flex; gap:16px; margin-bottom:16px;">
      <a routerLink="/">Catalog</a>
      <a routerLink="/checkout">Checkout ({{ cart.totalCount() }})</a>
      <a routerLink="/orders">Orders</a>
    </nav>
    <main>
      <router-outlet />
    </main>
  `,
})
export class App {
  readonly cart = inject(CartService);
}