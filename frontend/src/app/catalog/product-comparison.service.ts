import { Injectable, signal } from '@angular/core';
import { Product } from '../models/product.model';

@Injectable({ providedIn: 'root' })
export class ProductComparisonService {
  static readonly maxProducts = 4;

  readonly products = signal<Product[]>([]);
  readonly error = signal<string | null>(null);

  contains(productId: number): boolean {
    return this.products().some(product => product.id === productId);
  }

  toggle(product: Product): void {
    if (this.contains(product.id)) {
      this.remove(product.id);
      return;
    }
    if (this.products().length >= ProductComparisonService.maxProducts) {
      this.error.set('You can compare up to four products at a time.');
      return;
    }
    this.products.update(products => [...products, product]);
    this.error.set(null);
  }

  remove(productId: number): void {
    this.products.update(products => products.filter(product => product.id !== productId));
    this.error.set(null);
  }

  clear(): void {
    this.products.set([]);
    this.error.set(null);
  }
}
