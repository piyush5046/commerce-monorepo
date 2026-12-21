export interface CartApiItem {
  productId: number;
  sku: string;
  productName: string;
  unitPrice: number;
  availableStock: number;
  quantity: number;
  lineTotal: number;
}

export interface CartApiResponse {
  items: CartApiItem[];
  totalItems: number;
  subtotal: number;
}
