import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { ProductService } from './product.service';

describe('ProductService search', () => {
  it('sends search filters and pagination as query parameters', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    service.searchProducts({
      q: '100% & mouse', minPrice: 0, maxPrice: 20, inStock: true,
      categoryId: 8, sort: 'price_desc', page: 1, size: 20,
    }).subscribe();
    const request = http.expectOne((req) => req.url === `${environment.apiBaseUrl}/products/search`);
    expect(request.request.params.get('q')).toBe('100% & mouse');
    expect(request.request.params.get('minPrice')).toBe('0');
    expect(request.request.params.get('maxPrice')).toBe('20');
    expect(request.request.params.get('inStock')).toBe('true');
    expect(request.request.params.get('categoryId')).toBe('8');
    expect(request.request.params.get('sort')).toBe('price_desc');
    expect(request.request.params.get('page')).toBe('1');
    expect(request.request.params.get('size')).toBe('20');
    request.flush({ products: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
    http.verify();
  });
});
