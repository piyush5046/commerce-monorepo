export interface WishlistItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  notifyWhenAvailable: boolean;
  notifyOnPriceDrop: boolean;
  addedAt: string;
}
