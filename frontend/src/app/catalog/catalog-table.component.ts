//Table Component
//Subscribes to ProductService.getProducts() via toSignal and renders the rows in an HTML table.
import { CurrencyPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ProductService } from '../services/product.service';

@Component({
  selector: 'app-catalog-table',
  standalone: true,
  imports: [CurrencyPipe],
  template: `
    <h2>Products</h2>
    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>SKU</th>
          <th>Name</th>
          <th>Price</th>
          <th>Stock</th>
        </tr>
      </thead>
      <tbody>
        @for (product of products(); track product.id) {
          <tr>
            <td>{{ product.sku }}</td>
            <td>{{ product.name }}</td>
            <td>{{ product.price | currency }}</td>
            <td>{{ product.stockQuantity }}</td>
          </tr>
        } @empty {
          <tr>
            <td colspan="4">No products found.</td>
          </tr>
        }
      </tbody>
    </table>
  `,
})
export class CatalogTableComponent {
  private readonly productService = inject(ProductService);
  readonly products = toSignal(this.productService.getProducts(), { initialValue: [] });
}