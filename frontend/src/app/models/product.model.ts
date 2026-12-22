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
  description: string | null;
  imageUrl: string | null;
  category: Category | null;
  parentProductId?: number | null;
  variantSize?: string | null;
  variantColor?: string | null;
  hasVariants?: boolean;
  totalStock?: number;
}

export interface ProductVariantRequest {
  sku: string;
  size: string;
  color: string;
  price: number;
  stockQuantity: number;
}

export interface ProductRequest {
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  description: string;
  imageUrl: string;
  categoryId?: number;
  clearCategory?: boolean;
}

export type ProductSort = 'name_asc' | 'name_desc' | 'price_asc' | 'price_desc';

export interface ProductSearchFilters {
  q: string;
  minPrice?: number;
  maxPrice?: number;
  inStock: boolean;
  categoryId?: number;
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

export type InventoryStatus = 'all' | 'out_of_stock' | 'low_stock' | 'in_stock';

export interface InventoryItem {
  id: number;
  productId: number;
  name: string;
  sku: string;
  size: string | null;
  color: string | null;
  stockQuantity: number;
}

export interface InventoryPage {
  items: InventoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
import { Category } from './category.model';
