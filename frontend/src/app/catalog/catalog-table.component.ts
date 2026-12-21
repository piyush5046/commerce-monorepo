import { CurrencyPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { AuthService } from '../auth/auth.service';
import { Product, ProductRequest } from '../models/product.model';
import { CartService } from '../services/cart.service';
import { ProductService } from '../services/product.service';
import { ProductFormComponent } from './product-form.component';

@Component({
  selector: 'app-catalog-table',
  standalone: true,
  imports: [CurrencyPipe, ProductFormComponent],
  template: `
    <h2>Products</h2>

    @if (auth.isAdmin()) {
      <app-product-form
        [editingProduct]="editingProduct()"
        (save)="onSave($event)"
        (cancelEdit)="editingProduct.set(null)"
      />
    }

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }

    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>SKU</th>
          <th>Name</th>
          <th>Price</th>
          <th>Stock</th>
          <th>Actions</th>
        </tr>
      </thead>
      <tbody>
        @for (product of products(); track product.id) {
          <tr>
            <td>{{ product.sku }}</td>
            <td>{{ product.name }}</td>
            <td>{{ product.price | currency }}</td>
            <td>{{ product.stockQuantity }}</td>
            <td style="display:flex; gap:6px;">
              <button
                type="button"
                [disabled]="
                  product.stockQuantity <= 0 || cart.loading() || cart.syncing() || cart.updating()
                "
                (click)="cart.addProduct(product)"
              >
                Add to Cart
              </button>
              @if (auth.isAdmin()) {
                <button type="button" (click)="editingProduct.set(product)">Edit</button>
                <button type="button" (click)="onDelete(product.id)">Delete</button>
              }
            </td>
          </tr>
        } @empty {
          <tr>
            <td colspan="5">No products found.</td>
          </tr>
        }
      </tbody>
    </table>
  `,
})
export class CatalogTableComponent implements OnInit {
  private readonly productService = inject(ProductService);
  readonly cart = inject(CartService);
  readonly auth = inject(AuthService);

  readonly products = signal<Product[]>([]);
  readonly editingProduct = signal<Product | null>(null);
  readonly errorMessage = signal<string | null>(null);

  ngOnInit(): void {
    this.loadProducts();
  }

  loadProducts(): void {
    this.productService.getProducts().subscribe({
      next: (items) => {
        this.products.set(items);
        this.errorMessage.set(null);
      },
      error: () => this.errorMessage.set('Failed to load products.'),
    });
  }

  onSave(payload: ProductRequest): void {
    const editing = this.editingProduct();
    const request$ = editing
      ? this.productService.updateProduct(editing.id, payload)
      : this.productService.createProduct(payload);

    request$.subscribe({
      next: () => {
        this.editingProduct.set(null);
        this.loadProducts();
      },
      error: (err) => {
        this.errorMessage.set(
          err?.error?.message ?? 'Save failed (check duplicate SKU or fields).',
        );
      },
    });
  }

  onDelete(id: number): void {
    this.productService.deleteProduct(id).subscribe({
      next: () => {
        if (this.editingProduct()?.id === id) {
          this.editingProduct.set(null);
        }
        this.loadProducts();
      },
      error: () => this.errorMessage.set('Failed to delete product.'),
    });
  }
}
