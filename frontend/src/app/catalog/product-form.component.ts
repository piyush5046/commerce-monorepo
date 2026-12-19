import { Component, effect, input, output } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Product, ProductRequest } from '../models/product.model';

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
      <button type="submit" [disabled]="form.invalid">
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
  readonly save = output<ProductRequest>();
  readonly cancelEdit = output<void>();

  readonly form = this.fb.nonNullable.group({
    sku: ['', [Validators.required, Validators.maxLength(64)]],
    name: ['', [Validators.required, Validators.maxLength(255)]],
    price: [0, [Validators.required, Validators.min(0)]],
    stockQuantity: [0, [Validators.required, Validators.min(0)]],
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
        });
      } else {
        this.form.reset({ sku: '', name: '', price: 0, stockQuantity: 0 });
      }
    });
  }

  submit(): void {
    if (this.form.invalid) return;
    this.save.emit(this.form.getRawValue());
  }
}