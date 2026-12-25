import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { InventoryItem, InventoryMovementPage, InventoryPage, InventoryStatus, Product, ProductPriceHistory, ProductRequest, ProductSearchFilters, ProductSearchPage, ProductVariantRequest } from '../models/product.model';

@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/products`;
  private readonly inventoryUrl = `${environment.apiBaseUrl}/admin/inventory`;

  getInventory(status: InventoryStatus, threshold: number, q: string, page: number): Observable<InventoryPage> {
    const params = new HttpParams().set('status', status).set('threshold', threshold).set('q', q)
      .set('page', page).set('size', 20);
    return this.http.get<InventoryPage>(this.inventoryUrl, { params });
  }

  getInventoryMovements(productId: number | null, page: number): Observable<InventoryMovementPage> {
    let params = new HttpParams().set('page', page).set('size', 20);
    if (productId !== null) params = params.set('productId', productId);
    return this.http.get<InventoryMovementPage>(`${this.inventoryUrl}/movements`, { params });
  }

  updateStock(id: number, expectedStock: number, stockQuantity: number): Observable<InventoryItem> {
    return this.http.put<InventoryItem>(`${this.inventoryUrl}/${id}`, { expectedStock, stockQuantity });
  }

  updateReorderPoint(id: number, expectedReorderPoint: number | null, reorderPoint: number | null): Observable<InventoryItem> {
    return this.http.put<InventoryItem>(`${this.inventoryUrl}/${id}/reorder-point`, {
      expectedReorderPoint,
      enabled: reorderPoint !== null,
      reorderPoint,
    });
  }

  updateReplenishmentTarget(id: number, expectedTarget: number | null, replenishmentTarget: number | null): Observable<InventoryItem> {
    return this.http.put<InventoryItem>(`${this.inventoryUrl}/${id}/replenishment-target`, {
      expectedTarget,
      enabled: replenishmentTarget !== null,
      replenishmentTarget,
    });
  }

  updatePreferredSupplier(id: number, expectedSupplierId: number | null, supplierId: number | null): Observable<InventoryItem> {
    return this.http.put<InventoryItem>(`${this.inventoryUrl}/${id}/preferred-supplier`, {
      expectedSupplierId,
      enabled: supplierId !== null,
      supplierId,
    });
  }

  getProducts(): Observable<Product[]> {
    return this.http.get<Product[]>(this.apiUrl);
  }

  getProduct(id: number): Observable<Product> {
    return this.http.get<Product>(`${this.apiUrl}/${id}`);
  }

  getVariants(id: number): Observable<Product[]> {
    return this.http.get<Product[]>(`${this.apiUrl}/${id}/variants`);
  }

  getPriceHistory(id: number): Observable<ProductPriceHistory> {
    return this.http.get<ProductPriceHistory>(`${this.apiUrl}/${id}/price-history`);
  }

  createVariant(id: number, payload: ProductVariantRequest): Observable<Product> {
    return this.http.post<Product>(`${this.apiUrl}/${id}/variants`, payload);
  }

  updateVariant(id: number, variantId: number, payload: ProductVariantRequest): Observable<Product> {
    return this.http.put<Product>(`${this.apiUrl}/${id}/variants/${variantId}`, payload);
  }

  searchProducts(filters: ProductSearchFilters): Observable<ProductSearchPage> {
    let params = new HttpParams()
      .set('q', filters.q)
      .set('inStock', filters.inStock)
      .set('sort', filters.sort)
      .set('page', filters.page)
      .set('size', filters.size);
    if (filters.minPrice !== undefined) params = params.set('minPrice', filters.minPrice);
    if (filters.maxPrice !== undefined) params = params.set('maxPrice', filters.maxPrice);
    if (filters.categoryId !== undefined) params = params.set('categoryId', filters.categoryId);
    return this.http.get<ProductSearchPage>(`${this.apiUrl}/search`, { params });
  }

  createProduct(payload: ProductRequest): Observable<Product> {
    return this.http.post<Product>(this.apiUrl, payload);
  }

  updateProduct(id: number, payload: ProductRequest): Observable<Product> {
    return this.http.put<Product>(`${this.apiUrl}/${id}`, payload);
  }

  deleteProduct(id: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}