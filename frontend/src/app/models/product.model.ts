import { Category } from './category.model';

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

export interface ProductPriceHistoryPoint {
  id: number;
  price: number;
  recordedAt: string;
}

export interface ProductPriceHistory {
  productId: number;
  sku: string;
  currentPrice: number;
  lowestRecordedPrice: number | null;
  trackingStartedAt: string | null;
  totalRecords: number;
  truncated: boolean;
  points: ProductPriceHistoryPoint[];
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

export type InventoryStatus = 'all' | 'out_of_stock' | 'low_stock' | 'in_stock' | 'reorder';

export interface PreferredSupplier {
  id: number;
  name: string;
  active: boolean;
}

export interface InventoryItem {
  id: number;
  productId: number;
  name: string;
  sku: string;
  size: string | null;
  color: string | null;
  stockQuantity: number;
  reorderPoint: number | null;
  replenishmentTarget: number | null;
  incomingQuantity: string;
  suggestedOrderQuantity: number | null;
  preferredSupplier: PreferredSupplier | null;
}

export interface InventoryPage {
  items: InventoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
export type InventoryMovementReason =
  'INITIAL_STOCK' | 'ADMIN_ADJUSTMENT' | 'ORDER_PLACED' | 'ORDER_CANCELLED'
  | 'RETURN_RECEIVED' | 'RETURN_EXCHANGE' | 'PURCHASE_RECEIVED' | 'PURCHASE_RECEIPT_REVERSED' | 'CYCLE_COUNT';

export interface InventoryMovement {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  previousStock: number;
  newStock: number;
  change: number;
  reason: InventoryMovementReason;
  orderId: number | null;
  orderNumber: string | null;
  purchaseOrderId: number | null;
  cycleCountId: number | null;
  purchaseOrderReceiptId: number | null;
  actor: string | null;
  createdAt: string;
}

export interface InventoryMovementPage {
  items: InventoryMovement[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
