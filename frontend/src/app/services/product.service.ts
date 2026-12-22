import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Product, ProductRequest, ProductSearchFilters, ProductSearchPage, ProductVariantRequest } from '../models/product.model';

@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiBaseUrl}/products`;

  getProducts(): Observable<Product[]> {
    return this.http.get<Product[]>(this.apiUrl);
  }

  getProduct(id: number): Observable<Product> {
    return this.http.get<Product>(`${this.apiUrl}/${id}`);
  }

  getVariants(id: number): Observable<Product[]> {
    return this.http.get<Product[]>(`${this.apiUrl}/${id}/variants`);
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