export type PaymentStatus =
  | 'PENDING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'REFUND_PENDING'
  | 'PARTIALLY_REFUNDED'
  | 'REFUNDED'
  | 'REFUND_FAILED';

export interface PaymentResponse {
  id: number;
  orderId: number;
  status: PaymentStatus;
  paymentMethod: string;
  providerReference: string;
  checkoutUrl: string | null;
  refundReference: string | null;
  amount: number;
  createdAt: string;
}

export interface PaymentRequest {
  paymentMethod: string;
}
