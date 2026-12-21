import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import {
  AdminProductReview,
  ProductReview,
  ProductReviewsResponse,
} from '../models/product-review.model';

@Injectable({ providedIn: 'root' })
export class ProductReviewService {
  private readonly http = inject(HttpClient);
  private readonly productsUrl = `${environment.apiBaseUrl}/products`;
  private readonly reviewsUrl = `${environment.apiBaseUrl}/reviews`;

  getProductReviews(productId: number): Observable<ProductReviewsResponse> {
    return this.http.get<ProductReviewsResponse>(`${this.productsUrl}/${productId}/reviews`);
  }

  submitReview(
    productId: number,
    orderItemId: number,
    rating: number,
    reviewText: string,
  ): Observable<ProductReview> {
    return this.http.post<ProductReview>(`${this.productsUrl}/${productId}/reviews`, {
      orderItemId,
      rating,
      reviewText,
    });
  }

  getModeratableReviews(): Observable<AdminProductReview[]> {
    return this.http.get<AdminProductReview[]>(`${this.reviewsUrl}/moderation`);
  }

  moderateReview(id: number, decision: 'APPROVE' | 'HIDE'): Observable<AdminProductReview> {
    return this.http.patch<AdminProductReview>(`${this.reviewsUrl}/${id}`, { decision });
  }
}
