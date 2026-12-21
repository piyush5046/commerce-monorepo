import { ShippingAddressSnapshot } from './shipping-address.model';

export interface CartItem {
  productId: number;
  sku: string;
  name: string;
  price: number;
  quantity: number;
  availableStock?: number;
}

export interface CreateOrderRequest {
  items: { productId: number; quantity: number }[];
  shippingAddressId: number;
}

export interface OrderItemResponse {
  productId: number;
  skuSnapshot: string;
  productNameSnapshot: string;
  quantity: number;
  unitPriceSnapshot: number;
  lineTotal: number;
}

export interface OrderResponse {
  id: number;
  orderNumber: string;
  idempotencyKey: string;
  status: 'PENDING' | 'CONFIRMED' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';
  paymentStatus?: 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'REFUND_PENDING' | 'REFUNDED' | 'REFUND_FAILED' | null;
  totalAmount: number;
  createdAt: string;
  carrier?: string | null;
  trackingNumber?: string | null;
  shippedAt?: string | null;
  deliveredAt?: string | null;
  items: OrderItemResponse[];
  shippingAddress: ShippingAddressSnapshot | null;
}
