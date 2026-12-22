//Model
//Matches the JSON fields returned by Spring Boot's Product entity (id, sku, name, price, stockQuantity).
export interface Product {
  id: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  averageRating: number;
  reviewCount: number;
}

export interface ProductRequest {
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
}

export type ProductSort = 'name_asc' | 'name_desc' | 'price_asc' | 'price_desc';

export interface ProductSearchFilters {
  q: string;
  minPrice?: number;
  maxPrice?: number;
  inStock: boolean;
  sort: ProductSort;
  page: number;
  size: number;
}

export interface ProductSearchPage {
  products: Product[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}