import { computed, effect, Injectable, signal } from '@angular/core';
import { CartItem } from '../models/order.model';
import { Product } from '../models/product.model';

const STORAGE_KEY = 'commerce_cart_v1';

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly itemsSignal = signal<CartItem[]>(this.readStorage());

  readonly items = this.itemsSignal.asReadonly();
  readonly totalCount = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.quantity, 0)
  );
  readonly subtotal = computed(() =>
    this.itemsSignal().reduce((sum, item) => sum + item.price * item.quantity, 0)
  );

  constructor() {
    effect(() => {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(this.itemsSignal()));
    });
  }

  addProduct(product: Product): void {
    const current = [...this.itemsSignal()];
    const idx = current.findIndex((i) => i.productId === product.id);
    if (idx >= 0) {
      current[idx] = { ...current[idx], quantity: current[idx].quantity + 1 };
    } else {
      current.push({
        productId: product.id,
        sku: product.sku,
        name: product.name,
        price: product.price,
        quantity: 1,
      });
    }
    this.itemsSignal.set(current);
  }

  updateQuantity(productId: number, quantity: number): void {
    if (quantity <= 0) {
      this.removeItem(productId);
      return;
    }
    this.itemsSignal.set(
      this.itemsSignal().map((item) =>
        item.productId === productId ? { ...item, quantity } : item
      )
    );
  }

  removeItem(productId: number): void {
    this.itemsSignal.set(this.itemsSignal().filter((i) => i.productId !== productId));
  }

  clear(): void {
    this.itemsSignal.set([]);
  }

  private readStorage(): CartItem[] {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      return raw ? (JSON.parse(raw) as CartItem[]) : [];
    } catch {
      return [];
    }
  }
}