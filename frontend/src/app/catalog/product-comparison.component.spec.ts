import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { Product } from '../models/product.model';
import { StoreCurrencyService } from '../services/store-currency.service';
import { ProductService } from '../services/product.service';
import { ProductComparisonComponent } from './product-comparison.component';
import { ProductComparisonService } from './product-comparison.service';

describe('ProductComparisonComponent', () => {
  it('compares product details and variant prices, stock, sizes, and colors', async () => {
    const chair: Product = {
      id: 1, sku: 'CHAIR', name: 'Chair', price: 20, stockQuantity: 2, totalStock: 5,
      averageRating: 4.5, reviewCount: 8, description: 'Wooden chair', imageUrl: null,
      category: { id: 8, name: 'Furniture' }, hasVariants: true,
    };
    const lamp: Product = {
      id: 2, sku: 'LAMP', name: 'Lamp', price: 35, stockQuantity: 0, totalStock: 0,
      averageRating: 0, reviewCount: 0, description: null, imageUrl: null,
      category: null,
    };
    const blueChair: Product = {
      ...chair, id: 3, sku: 'CHAIR-BLUE', price: 24, stockQuantity: 3,
      variantSize: 'M', variantColor: 'Blue', parentProductId: chair.id,
    };
    const comparison = new ProductComparisonService();
    comparison.toggle(chair);
    comparison.toggle(lamp);
    const getVariants = vi.fn().mockReturnValue(of([chair, blueChair]));

    await TestBed.configureTestingModule({
      imports: [ProductComparisonComponent],
      providers: [
        provideRouter([]),
        { provide: StoreCurrencyService, useValue: { currency: signal('USD') } },
        { provide: ProductComparisonService, useValue: comparison },
        { provide: ProductService, useValue: { getVariants } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProductComparisonComponent);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(getVariants).toHaveBeenCalledWith(chair.id);
    expect(text).toContain('Furniture');
    expect(text).toContain('In stock (5)');
    expect(text).toContain('Out of stock');
    expect(text).toContain('Size: M, Color: Blue');
    expect(text).toContain('USD 24.00');
    expect(text).toContain('No description available.');
  });
});
