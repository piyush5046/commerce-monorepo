import { Component, effect, input, output } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Product, ProductRequest } from '../models/product.model';
import { Category } from '../models/category.model';

@Component({
  selector: 'app-product-form',
  standalone: true,
  imports: [ReactiveFormsModule],
  template: `
    <form [formGroup]="form" (ngSubmit)="submit()" style="display:flex; gap:8px; flex-wrap:wrap; margin-bottom:16px;">
      <input type="text" placeholder="SKU" formControlName="sku" />
      <input type="text" placeholder="Name" formControlName="name" />
      <input type="number" step="0.01" placeholder="Price" formControlName="price" />
      <input type="number" placeholder="Stock" formControlName="stockQuantity" />
      <label>
        Category
        <select formControlName="categoryId">
          <option value="">Uncategorized</option>
          @for (category of categories(); track category.id) {
            <option [value]="category.id">{{ category.name }}</option>
          }
        </select>
      </label>
      <textarea placeholder="Description (optional)" aria-label="Description" formControlName="description"></textarea>
      <input type="url" placeholder="Image URL (optional)" aria-label="Image URL" formControlName="imageUrl" />
      @if (form.controls.imageUrl.invalid && form.controls.imageUrl.touched) {
        <span role="alert">Enter a valid HTTP or HTTPS image URL (up to 2048 characters).</span>
      }
      <button type="submit" [disabled]="form.invalid || categoriesUnavailable()">
        {{ editingProduct() ? 'Update' : 'Add' }} Product
      </button>
      @if (editingProduct()) {
        <button type="button" (click)="cancelEdit.emit()">Cancel</button>
      }
    </form>
  `,
})
export class ProductFormComponent {
  private readonly fb = new FormBuilder();

  readonly editingProduct = input<Product | null>(null);
  readonly categories = input<Category[]>([]);
  readonly categoriesUnavailable = input(false);
  readonly save = output<ProductRequest>();
  readonly cancelEdit = output<void>();

  readonly form = this.fb.nonNullable.group({
    sku: ['', [Validators.required, Validators.maxLength(64)]],
    name: ['', [Validators.required, Validators.maxLength(255)]],
    price: [0, [Validators.required, Validators.min(0)]],
    stockQuantity: [0, [Validators.required, Validators.min(0)]],
    description: ['', [Validators.maxLength(5000)]],
    imageUrl: ['', [Validators.maxLength(2048), Validators.pattern(/^https?:\/\/\S+$/i)]],
    categoryId: [''],
  });

  constructor() {
    effect(() => {
      const current = this.editingProduct();
      if (current) {
        this.form.setValue({
          sku: current.sku,
          name: current.name,
          price: current.price,
          stockQuantity: current.stockQuantity,
          description: current.description ?? '',
          imageUrl: current.imageUrl ?? '',
          categoryId: current.category ? String(current.category.id) : '',
        });
      } else {
        this.form.reset({ sku: '', name: '', price: 0, stockQuantity: 0, description: '', imageUrl: '', categoryId: '' });
      }
    });
  }

  submit(): void {
    if (this.form.invalid || this.categoriesUnavailable()) return;
    const value = this.form.getRawValue();
    const categoryId = value.categoryId ? Number(value.categoryId) : undefined;
    const { categoryId: _categoryId, ...product } = value;
    this.save.emit({ ...product, imageUrl: value.imageUrl.trim(), categoryId, clearCategory: categoryId === undefined });
  }
}