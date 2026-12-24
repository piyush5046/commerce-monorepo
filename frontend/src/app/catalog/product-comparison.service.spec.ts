import { Product } from '../models/product.model';
import { ProductComparisonService } from './product-comparison.service';

describe('ProductComparisonService', () => {
  const product = (id: number): Product => ({
    id,
    sku: `SKU-${id}`,
    name: `Product ${id}`,
    price: id * 10,
    stockQuantity: 1,
    averageRating: 0,
    reviewCount: 0,
    description: null,
    imageUrl: null,
    category: null,
  });

  it('limits comparisons to four while allowing removal and re-selection', () => {
    const comparison = new ProductComparisonService();
    const products = [1, 2, 3, 4, 5].map(product);

    products.slice(0, 4).forEach(item => comparison.toggle(item));
    comparison.toggle(products[4]);
    expect(comparison.products().map(item => item.id)).toEqual([1, 2, 3, 4]);
    expect(comparison.error()).toContain('up to four');

    comparison.toggle(products[1]);
    comparison.toggle(products[4]);
    expect(comparison.products().map(item => item.id)).toEqual([1, 3, 4, 5]);
    expect(comparison.error()).toBeNull();
  });
});
