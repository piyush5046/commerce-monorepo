export type WishlistPriority = 'LOW' | 'NORMAL' | 'HIGH';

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
  giftPurchasedElsewhereReports: WishlistGiftPurchaseReport[];
  giftThankYouEntries?: WishlistGiftThankYouEntry[];
  giftRemainingQuantity: number;
  priority: WishlistPriority;
  giftNote: string | null;
  giftCategory: string | null;
  addedAt: string;
}

export interface WishlistShareStatus {
  active: boolean;
  closed: boolean;
  eventName: string | null;
  eventDate: string | null;
  eventNote: string | null;
  eventReminderEnabled: boolean;
  eventReminderDaysBefore: number;
}

export interface WishlistRegistry {
  id: number;
  name: string;
  defaultRegistry: boolean;
  owner: boolean;
  shareActive: boolean;
  closed: boolean;
  eventName: string | null;
  eventDate: string | null;
  eventNote: string | null;
  eventReminderEnabled: boolean;
  eventReminderDaysBefore: number;
}

export interface WishlistRegistryInvitation {
  id: number;
  registryId: number;
  registryName: string;
  ownerName: string;
  invitedAt: string;
}

export interface WishlistRegistryCollaborator {
  userId: number;
  email: string;
  displayName: string | null;
  status: 'PENDING' | 'ACCEPTED';
  invitedAt: string;
  acceptedAt: string | null;
}

export interface WishlistRegistryActivity {
  id: number;
  actorName: string;
  action: string;
  summary: string;
  occurredAt: string;
}

export interface WishlistShareToken {
  token: string;
}

export interface VariantStockAlertStatus {
  variantId: number;
  notifyWhenAvailable: boolean;
}

export interface VariantPriceDropAlertStatus {
  variantId: number;
  notifyOnPriceDrop: boolean;
}

export interface WishlistGiftReservationToken {
  token: string;
  quantity: number;
  expiresAt: string | null;
}

export interface WishlistGiftPurchaseToken {
  token: string;
  quantity: number;
}

export interface WishlistGiftPurchaseReport {
  id: number;
  quantity: number;
  reportedAt: string;
}

export interface WishlistGiftThankYouEntry {
  id: number;
  quantity: number;
  thanked: boolean;
  note: string | null;
}

export interface WishlistGiftReservationStatus {
  expiresAt: string;
  available: boolean;
  expired: boolean;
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
  priority: WishlistPriority;
  giftNote: string | null;
  giftCategory: string | null;
}

export interface SharedWishlistResponse {
  items: SharedWishlistItem[];
  closed: boolean;
  eventName: string | null;
  eventDate: string | null;
  eventNote: string | null;
}
