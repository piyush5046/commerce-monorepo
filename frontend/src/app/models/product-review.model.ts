export interface ProductReview {
  id: number;
  productId: number;
  rating: number;
  reviewText: string;
  verifiedPurchase: boolean;
  createdAt: string;
}

export interface ProductReviewsResponse {
  reviews: ProductReview[];
  totalReviews: number;
}

export interface AdminProductReview {
  id: number;
  productId: number;
  productName: string;
  orderId: number;
  orderNumber: string;
  rating: number;
  reviewText: string;
  status: 'PENDING' | 'APPROVED' | 'HIDDEN';
  createdAt: string;
  moderatedAt: string | null;
}
