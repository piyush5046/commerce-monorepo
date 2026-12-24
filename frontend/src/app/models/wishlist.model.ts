export interface WishlistItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  notifyWhenAvailable: boolean;
  notifyOnPriceDrop: boolean;
  giftReserved: boolean;
  addedAt: string;
}

export interface WishlistShareStatus {
  active: boolean;
}

export interface WishlistShareToken {
  token: string;
}

export interface WishlistGiftReservationToken {
  token: string;
}

export interface SharedWishlistItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  totalStock: number;
  hasVariants: boolean;
  imageUrl: string | null;
  giftReserved: boolean;
}

export interface SharedWishlistResponse {
  items: SharedWishlistItem[];
}
