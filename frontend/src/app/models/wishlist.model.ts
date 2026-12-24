export interface WishlistItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
  notifyWhenAvailable: boolean;
  notifyOnPriceDrop: boolean;
  giftReserved: boolean;
  giftDesiredQuantity: number;
  giftReservedQuantity: number;
  giftPurchasedQuantity: number;
  giftRemainingQuantity: number;
  addedAt: string;
}

export interface WishlistShareStatus {
  active: boolean;
  closed: boolean;
  eventName: string | null;
  eventDate: string | null;
  eventNote: string | null;
}

export interface WishlistShareToken {
  token: string;
}

export interface WishlistGiftReservationToken {
  token: string;
  quantity: number;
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
  giftDesiredQuantity: number;
  giftReservedQuantity: number;
  giftPurchasedQuantity: number;
  giftRemainingQuantity: number;
}

export interface SharedWishlistResponse {
  items: SharedWishlistItem[];
  closed: boolean;
  eventName: string | null;
  eventDate: string | null;
  eventNote: string | null;
}
