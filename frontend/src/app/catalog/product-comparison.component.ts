import { DecimalPipe } from '@angular/common';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { Product } from '../models/product.model';
import { MoneyPipe } from '../services/money.pipe';
import { ProductService } from '../services/product.service';
import { ProductComparisonService } from './product-comparison.service';

@Component({
  selector: 'app-product-comparison',
  standalone: true,
  imports: [DecimalPipe, MoneyPipe, RouterLink],
  template: `
    <h2>Compare products</h2>
    @if (comparison.error()) { <p role="alert">{{ comparison.error() }}</p> }
    @if (comparison.products(); as products) {
      @if (products.length === 0) {
        <p>No products selected to compare.</p>
        <a routerLink="/">Browse products</a>
      } @else {
        <p>Compare up to four products. Prices and stock can change before checkout.</p>
        <button type="button" (click)="comparison.clear()">Clear comparison</button>
        <div style="overflow-x:auto;">
          <table border="1" cellpadding="8">
            <thead>
              <tr>
                <th scope="col">Product details</th>
                @for (product of products; track product.id) {
                  <th scope="col">
                    <a [routerLink]="['/products', product.id]">{{ product.name }}</a>
                    <button type="button" (click)="comparison.remove(product.id)"
                      [attr.aria-label]="'Remove ' + product.name + ' from comparison'">Remove</button>
                  </th>
                }
              </tr>
            </thead>
            <tbody>
              <tr>
                <th scope="row">Image</th>
                @for (product of products; track product.id) {
                  <td>
                    @if (product.imageUrl) {
                      <img [src]="product.imageUrl" [alt]="product.name"
                        style="max-width:160px; max-height:160px;" />
                    } @else { No image }
                  </td>
                }
              </tr>
              <tr>
                <th scope="row">SKU</th>
                @for (product of products; track product.id) { <td>{{ product.sku }}</td> }
              </tr>
              <tr>
                <th scope="row">Default price</th>
                @for (product of products; track product.id) { <td>{{ product.price | money }}</td> }
              </tr>
              <tr>
                <th scope="row">Rating</th>
                @for (product of products; track product.id) {
                  <td>{{ product.averageRating | number:'1.1-1' }} / 5 ({{ product.reviewCount }} reviews)</td>
                }
              </tr>
              <tr>
                <th scope="row">Availability</th>
                @for (product of products; track product.id) {
                  <td>
                    @if ((product.totalStock ?? product.stockQuantity) > 0) {
                      In stock ({{ product.totalStock ?? product.stockQuantity }})
                    } @else { Out of stock }
                  </td>
                }
              </tr>
              <tr>
                <th scope="row">Category</th>
                @for (product of products; track product.id) { <td>{{ product.category?.name ?? 'Uncategorized' }}</td> }
              </tr>
              <tr>
                <th scope="row">Description</th>
                @for (product of products; track product.id) {
                  <td>{{ product.description || 'No description available.' }}</td>
                }
              </tr>
              <tr>
                <th scope="row">Size and color options</th>
                @for (product of products; track product.id) {
                  <td>
                    @if (product.hasVariants) {
                      @if (variantLoading()[product.id]) {
                        <span>Loading options...</span>
                      } @else if (variantErrors()[product.id]) {
                        <span role="alert">Could not load options.</span>
                        <button type="button" (click)="loadVariants(product)">Retry options</button>
                      } @else {
                        <ul>
                          @for (variant of variantsFor(product.id); track variant.id) {
                            <li>
                              {{ optionLabel(variant) }} — {{ variant.price | money }} —
                              {{ variant.stockQuantity > 0 ? 'In stock (' + variant.stockQuantity + ')' : 'Out of stock' }}
                            </li>
                          } @empty {
                            <li>No options available.</li>
                          }
                        </ul>
                      }
                    } @else {
                      No additional options
                    }
                  </td>
                }
              </tr>
            </tbody>
          </table>
        </div>
      }
    }
  `,
})
export class ProductComparisonComponent implements OnInit, OnDestroy {
  readonly comparison = inject(ProductComparisonService);
  private readonly productService = inject(ProductService);
  readonly variants = signal<Record<number, Product[]>>({});
  readonly variantLoading = signal<Record<number, boolean>>({});
  readonly variantErrors = signal<Record<number, boolean>>({});
  private readonly requests = new Subscription();

  ngOnInit(): void {
    for (const product of this.comparison.products()) {
      if (product.hasVariants) this.loadVariants(product);
    }
  }

  ngOnDestroy(): void {
    this.requests.unsubscribe();
  }

  variantsFor(productId: number): Product[] {
    return this.variants()[productId] ?? [];
  }

  optionLabel(product: Product): string {
    const labels = [
      product.variantSize && `Size: ${product.variantSize}`,
      product.variantColor && `Color: ${product.variantColor}`,
    ].filter(Boolean);
    return labels.join(', ') || 'Default option';
  }

  loadVariants(product: Product): void {
    this.variantLoading.update(current => ({ ...current, [product.id]: true }));
    this.variantErrors.update(current => ({ ...current, [product.id]: false }));
    this.requests.add(this.productService.getVariants(product.id).subscribe({
      next: variants => {
        this.variants.update(current => ({ ...current, [product.id]: variants }));
        this.variantLoading.update(current => ({ ...current, [product.id]: false }));
      },
      error: () => {
        this.variantLoading.update(current => ({ ...current, [product.id]: false }));
        this.variantErrors.update(current => ({ ...current, [product.id]: true }));
      },
    }));
  }
}
