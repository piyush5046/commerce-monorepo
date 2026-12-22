import { TestBed } from '@angular/core/testing';
import { Product } from '../models/product.model';
import { ProductFormComponent } from './product-form.component';

describe('ProductFormComponent', () => {
  it('edits and clears product details and rejects invalid image URLs', () => {
    TestBed.configureTestingModule({ imports: [ProductFormComponent] });
    const fixture = TestBed.createComponent(ProductFormComponent);
    const product: Product = {
      id: 1, sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 3,
      description: 'Description', imageUrl: 'https://example.com/chair.png',
      category: { id: 8, name: 'Furniture' },
      averageRating: 0, reviewCount: 0,
    };
    fixture.componentRef.setInput('editingProduct', product);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    const save = vi.fn();
    component.save.subscribe(save);
    expect(component.form.controls.description.value).toBe('Description');
    expect(component.form.controls.imageUrl.value).toBe(product.imageUrl);
    expect(component.form.controls.categoryId.value).toBe('8');

    component.submit();
    expect(save).toHaveBeenCalledWith({
      sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 3,
      description: 'Description', imageUrl: 'https://example.com/chair.png',
      categoryId: 8, clearCategory: false,
    });
    save.mockClear();
    component.form.controls.imageUrl.setValue('javascript:alert(1)');
    component.submit();
    expect(save).not.toHaveBeenCalled();
    component.form.controls.description.setValue('');
    component.form.controls.imageUrl.setValue('');
    component.form.controls.categoryId.setValue('');
    component.submit();
    expect(save).toHaveBeenCalledWith({
      sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 3, description: '', imageUrl: '',
      categoryId: undefined, clearCategory: true,
    });
  });
});
