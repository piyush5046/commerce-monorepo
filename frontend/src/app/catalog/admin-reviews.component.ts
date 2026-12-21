import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { AdminProductReview } from '../models/product-review.model';
import { ProductReviewService } from '../services/product-review.service';

@Component({
  selector: 'app-admin-reviews',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h2>Product review moderation</h2>
    @if (error()) {
      <p role="alert" style="color:#b91c1c;">{{ error() }}</p>
    }

    <ul>
      @for (review of reviews(); track review.id) {
        <li style="margin-bottom:20px;">
          <strong>{{ review.productName }}</strong>
          · {{ review.rating }} / 5
          · {{ review.status }}
          · Order {{ review.orderNumber }}
          · Submitted {{ review.createdAt | date:'medium' }}
          <p>{{ review.reviewText }}</p>
          @if (review.status === 'PENDING') {
            <button type="button" (click)="moderate(review.id, 'APPROVE')">Approve</button>
          }
          <button type="button" (click)="moderate(review.id, 'HIDE')">Hide</button>
        </li>
      } @empty {
        <li>No reviews require moderation.</li>
      }
    </ul>
  `,
})
export class AdminReviewsComponent implements OnInit {
  private readonly reviewService = inject(ProductReviewService);
  readonly reviews = signal<AdminProductReview[]>([]);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.error.set(null);
    this.reviewService.getModeratableReviews().subscribe({
      next: (reviews) => this.reviews.set(reviews),
      error: (error) => this.error.set(error.error?.message ?? 'Could not load pending reviews.'),
    });
  }

  moderate(id: number, decision: 'APPROVE' | 'HIDE'): void {
    this.error.set(null);
    this.reviewService.moderateReview(id, decision).subscribe({
      next: () => this.reload(),
      error: (error) => this.error.set(error.error?.message ?? 'Could not moderate this review.'),
    });
  }
}
