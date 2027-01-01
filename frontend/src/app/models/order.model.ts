import { ShippingAddressSnapshot } from './shipping-address.model';

export interface CartItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  quantity: number;
  availableStock?: number;
  size?: string | null;
  color?: string | null;
}

export interface CreateOrderRequest {
  items: { productId: number; quantity: number }[];
  shippingAddressId: number;
}

export interface GuestCheckoutRequest {
  email: string;
  shippingAddress: import('./shipping-address.model').ShippingAddressInput;
  items: { productId: number; quantity: number }[];
  couponCode?: string | null;
  shippingOptionCode: string;
  quotedTotalAmount?: number;
  quotedCurrency?: string;
  giftReservationTokens?: string[];
}

export interface GuestCheckoutResponse {
  order: OrderResponse;
  accessToken: string;
}

export interface OrderItemResponse {
  id: number;
  productId: number;
  skuSnapshot: string;
  productNameSnapshot: string;
  quantity: number;
  unitPriceSnapshot: number;
  lineTotal: number;
  reviewSubmitted: boolean;
  variantSizeSnapshot?: string | null;
  variantColorSnapshot?: string | null;
  productFamilyId?: number;
}

export interface BuyAgainItem {
  orderItemId: number;
  productId: number;
  name: string;
  sku: string;
  size: string | null;
  color: string | null;
  quantity: number;
  originalPrice: number;
  currentPrice: number;
  availableStock: number;
  inCart: number;
  available: boolean;
}

export interface BuyAgainPreview {
  originalCurrency: string | null;
  cartVersion: number;
  items: BuyAgainItem[];
}

export type ReturnStatus =
  | 'REQUESTED'
  | 'APPROVED'
  | 'IN_TRANSIT'
  | 'RECEIVED'
  | 'REJECTED'
  | 'REFUND_PENDING'
  | 'PARTIALLY_REFUNDED'
  | 'REFUNDED'
  | 'REFUND_FAILED'
  | 'EXCHANGE_PENDING'
  | 'EXCHANGED';

export interface ReturnRequestResponse {
  id: number;
  orderId: number;
  status: ReturnStatus;
  reason: string;
  refundAmount: number;
  items: ReturnItemResponse[];
  adminNote: string | null;
  returnCarrier: string | null;
  returnTrackingNumber: string | null;
  returnTrackingUrl: string | null;
  requestedAt: string;
  reviewedAt: string | null;
  receivedAt: string | null;
  completedAt: string | null;
  exchange?: ReturnExchangeResponse | null;
}

export interface ReturnExchangeResponse {
  productId: number;
  productName: string;
  sku: string;
  variantSize: string | null;
  variantColor: string | null;
  productFamilyId: number;
  originalProductId: number;
  unitPrice: number;
  quantity: number;
  carrier: string | null;
  trackingNumber: string | null;
  trackingUrl: string | null;
  shippedAt: string | null;
}

export interface ReturnItemResponse {
  orderItemId: number;
  productName: string;
  sku: string;
  quantity: number;
}

export interface OrderResponse {
  id: number;
  orderNumber: string;
  idempotencyKey: string;
  status: 'PENDING' | 'CONFIRMED' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';
  paymentStatus?: 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'REFUND_PENDING' | 'PARTIALLY_REFUNDED'
    | 'REFUNDED' | 'REFUND_FAILED' | null;
  currency: string | null;
  subtotalAmount: number;
  discountAmount: number;
  shippingAmount: number;
  shippingOptionCode: string;
  taxAmount: number;
  taxRate: number;
  couponCode: string | null;
  totalAmount: number;
  createdAt: string;
  carrier?: string | null;
  trackingNumber?: string | null;
  trackingUrl?: string | null;
  estimatedDeliveryAt?: string | null;
  shippedAt?: string | null;
  deliveredAt?: string | null;
  items: OrderItemResponse[];
  shippingAddress: ShippingAddressSnapshot | null;
  returnRequest?: ReturnRequestResponse | null;
  returnRequests?: ReturnRequestResponse[];
}

export function returnRequestsFor(order: OrderResponse): ReturnRequestResponse[] {
  return order.returnRequests ?? (order.returnRequest ? [order.returnRequest] : []);
}

export function availableReturnQuantity(order: OrderResponse, orderItemId: number): number {
  const item = order.items.find(candidate => candidate.id === orderItemId);
  if (!item) return 0;
  const reserved = returnRequestsFor(order)
    .filter(request => request.status !== 'REJECTED')
    .flatMap(request => request.items)
    .filter(returnItem => returnItem.orderItemId === orderItemId)
    .reduce((total, returnItem) => total + returnItem.quantity, 0);
  return Math.max(0, item.quantity - reserved);
}

export function canRequestReturn(order: OrderResponse): boolean {
  return order.status === 'DELIVERED'
    && ['SUCCEEDED', 'REFUND_PENDING', 'PARTIALLY_REFUNDED', 'REFUNDED', 'REFUND_FAILED']
      .includes(order.paymentStatus ?? '')
    && order.items.some(item => availableReturnQuantity(order, item.id) > 0);
}

export interface OrderSearchFilters {
  q: string;
  status: '' | OrderResponse['status'];
  paymentStatus: '' | 'NOT_PAID' | NonNullable<OrderResponse['paymentStatus']>;
  from: string;
  to: string;
}

export interface OrderSearchPage {
  orders: OrderResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CouponQuote {
  code: string;
  type: 'PERCENTAGE' | 'FIXED_AMOUNT';
  subtotal: number;
  discountAmount: number;
  totalAmount: number;
}

export interface CheckoutQuote {
  currency: string;
  subtotalAmount: number;
  discountAmount: number;
  shippingAmount: number;
  taxAmount: number;
  taxRate: number;
  couponCode: string | null;
  totalAmount: number;
  shippingOptionCode: string;
  shippingOptions: ShippingOptionQuote[];
}

export interface OrderActivity {
  id: number;
  category: 'ORDER' | 'PAYMENT' | 'RETURN';
  status: string;
  createdAt: string;
  actor: string | null;
}

export interface OrderTimeline {
  events: OrderActivity[];
  page: number;
  hasNext: boolean;
}

export type ShipmentTrackingStatus =
  | 'PICKED_UP'
  | 'IN_TRANSIT'
  | 'OUT_FOR_DELIVERY'
  | 'DELIVERY_EXCEPTION'
  | 'DELIVERED';

export interface ShipmentTrackingEvent {
  id: number;
  status: ShipmentTrackingStatus;
  occurredAt: string;
  location: string | null;
}

export interface ShipmentTrackingTimeline {
  events: ShipmentTrackingEvent[];
  page: number;
  hasNext: boolean;
}

export interface ShippingOptionQuote {
  code: string;
  label: string;
  shippingAmount: number;
  taxAmount: number;
  taxRate: number;
  totalAmount: number;
}

export interface Coupon {
  id: number;
  code: string;
  type: 'PERCENTAGE' | 'FIXED_AMOUNT';
  value: number;
  expiresAt: string | null;
  maxRedemptions: number | null;
  redemptionCount: number;
  active: boolean;
  createdAt: string;
}
