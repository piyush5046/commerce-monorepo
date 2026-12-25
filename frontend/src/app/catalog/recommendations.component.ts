import { DecimalPipe } from '@angular/common';
import { Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { MoneyPipe } from '../services/money.pipe';
import { RecommendationService, Recommendations } from '../services/recommendation.service';

@Component({
  selector: 'app-recommendations',
  standalone: true,
  imports: [DecimalPipe, MoneyPipe, RouterLink],
  template: `
    <section aria-label="Product recommendations">
      @if (loading()) {
        <p>Loading recommendations...</p>
      } @else if (error()) {
        <p role="alert">{{ error() }}</p>
        <button type="button" (click)="retry()">Retry recommendations</button>
      } @else if (result(); as recommendations) {
        <h3>{{ heading(recommendations) }}</h3>
        @if (recommendations.source === 'PERSONALIZED') {
          <p>Based on your purchases and saved products, with top-rated products as needed.</p>
        } @else if (recommendations.source === 'POPULAR') {
          <p>Not enough activity for a more specific recommendation yet.</p>
        }
        <ul>
          @for (product of recommendations.products; track product.id) {
            <li>
              <a [routerLink]="['/products', product.id]">{{ product.name }}</a>
              — {{ product.price | money }} @if (product.hasVariants) { (default option) }
              — {{ product.averageRating | number:'1.1-1' }} / 5 ({{ product.reviewCount }} reviews)
            </li>
          } @empty {
            <li>No recommendations are currently available.</li>
          }
        </ul>
      }
    </section>
  `,
})
export class RecommendationsComponent {
  readonly mode = input.required<'personalized' | 'together'>();
  readonly productIds = input<number[]>([]);
  private readonly recommendations = inject(RecommendationService);
  private readonly auth = inject(AuthService);
  private readonly retryCount = signal(0);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly result = signal<Recommendations | null>(null);

  constructor() {
    effect(onCleanup => {
      this.auth.token();
      this.retryCount();
      const mode = this.mode();
      const ids = [...new Set(this.productIds())];
      this.result.set(null);
      this.error.set(null);
      this.loading.set(false);
      if (mode === 'together' && ids.length === 0) return;
      if (ids.length > 100) {
        this.error.set('Recommendations are available for carts with up to 100 distinct items.');
        return;
      }
      this.loading.set(true);
      const request = mode === 'personalized'
        ? this.recommendations.personalized()
        : this.recommendations.together(ids);
      const subscription = request.subscribe({
        next: result => {
          this.result.set(result);
          this.loading.set(false);
        },
        error: () => {
          this.error.set('Could not load recommendations.');
          this.loading.set(false);
        },
      });
      onCleanup(() => subscription.unsubscribe());
    });
  }

  retry(): void {
    this.retryCount.update(count => count + 1);
  }

  heading(result: Recommendations): string {
    if (result.source === 'TOGETHER') return 'Frequently bought together';
    if (result.source === 'PERSONALIZED') return 'Recommended for you';
    return 'Top-rated products';
  }
}
