export type PaymentStatus = 'PENDING' | 'SUCCEEDED' | 'FAILED';

export interface PaymentResponse {
  id: number;
  orderId: number;
  status: PaymentStatus;
  paymentMethod: string;
  providerReference: string;
  checkoutUrl: string | null;
  amount: number;
  createdAt: string;
}

export interface PaymentRequest {
  paymentMethod: string;
}
