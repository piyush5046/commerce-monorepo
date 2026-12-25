import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ProductPriceHistory } from '../models/product.model';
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

  it('loads public price history for the selected SKU', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    let history: ProductPriceHistory | undefined;
    service.getPriceHistory(13).subscribe((response) => (history = response));
    http.expectOne({
      method: 'GET',
      url: `${environment.apiBaseUrl}/products/13/price-history`,
    }).flush({
      productId: 13,
      sku: 'CHAIR-BLUE',
      currentPrice: 18,
      lowestRecordedPrice: 18,
      trackingStartedAt: '2026-12-24T00:00:00Z',
      totalRecords: 2,
      truncated: false,
      points: [
        { id: 1, price: 20, recordedAt: '2026-12-20T00:00:00Z' },
        { id: 2, price: 18, recordedAt: '2026-12-24T00:00:00Z' },
      ],
    });
    expect(history?.sku).toBe('CHAIR-BLUE');
    expect(history?.points).toHaveLength(2);
    http.verify();
  });

  it('sends inventory filters and guarded stock updates to the admin API', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    service.getInventory('low_stock', 5, 'chair', 1).subscribe();
    const list = http.expectOne((req) => req.url === `${environment.apiBaseUrl}/admin/inventory`);
    expect(list.request.params.get('status')).toBe('low_stock');
    expect(list.request.params.get('threshold')).toBe('5');
    expect(list.request.params.get('q')).toBe('chair');
    expect(list.request.params.get('page')).toBe('1');
    list.flush({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });

    service.updateStock(12, 3, 8).subscribe();
    const update = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ expectedStock: 3, stockQuantity: 8 });
    update.flush({});
    http.verify();
  });

  it('sends a guarded reorder-point change and supports disabling it', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    service.updateReorderPoint(12, null, 0).subscribe();
    const enable = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/reorder-point`);
    expect(enable.request.method).toBe('PUT');
    expect(enable.request.body).toEqual({ expectedReorderPoint: null, enabled: true, reorderPoint: 0 });
    enable.flush({});
    service.updateReorderPoint(12, 0, null).subscribe();
    const disable = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/reorder-point`);
    expect(disable.request.body).toEqual({ expectedReorderPoint: 0, enabled: false, reorderPoint: null });
    disable.flush({});
    http.verify();
  });

  it('sends a guarded replenishment target change', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    service.updateReplenishmentTarget(12, null, 20).subscribe();
    const update = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/replenishment-target`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ expectedTarget: null, enabled: true, replenishmentTarget: 20 });
    update.flush({});
    service.updateReplenishmentTarget(12, 20, null).subscribe();
    const disable = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/replenishment-target`);
    expect(disable.request.body).toEqual({ expectedTarget: 20, enabled: false, replenishmentTarget: null });
    disable.flush({});
    http.verify();
  });

  it('sends guarded preferred-supplier assignments and clears', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ProductService);
    service.updatePreferredSupplier(12, null, 7).subscribe();
    const assign = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/preferred-supplier`);
    expect(assign.request.method).toBe('PUT');
    expect(assign.request.body).toEqual({ expectedSupplierId: null, enabled: true, supplierId: 7 });
    assign.flush({});
    service.updatePreferredSupplier(12, 7, null).subscribe();
    const clear = http.expectOne(`${environment.apiBaseUrl}/admin/inventory/12/preferred-supplier`);
    expect(clear.request.body).toEqual({ expectedSupplierId: 7, enabled: false, supplierId: null });
    clear.flush({});
    http.verify();
  });
});
