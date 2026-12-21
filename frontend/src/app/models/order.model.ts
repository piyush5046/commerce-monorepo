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
  totalAmount: number;
  createdAt: string;
  items: OrderItemResponse[];
  shippingAddress: ShippingAddressSnapshot | null;
}
