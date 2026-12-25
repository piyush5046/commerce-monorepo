import { DatePipe, DecimalPipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subscription, of, switchMap } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { ProductReviewService } from '../services/product-review.service';
import { ProductService } from '../services/product.service';
import { CartService } from '../services/cart.service';
import { WishlistService } from '../services/wishlist.service';
import { Product, ProductPriceHistory, ProductPriceHistoryPoint } from '../models/product.model';
import { ProductReviewsResponse } from '../models/product-review.model';
import { ProductComparisonService } from './product-comparison.service';
import { ProductQuestion } from '../models/product-question.model';
import { ProductQuestionService } from '../services/product-question.service';
import { GiftRegistryCheckoutService } from '../services/gift-registry-checkout.service';
import { RecommendationsComponent } from './recommendations.component';

@Component({
  selector: 'app-product-detail',
  standalone: true,
  imports: [MoneyPipe, DatePipe, DecimalPipe, RouterLink, RecommendationsComponent],
  template: `
    <p><a routerLink="/">Back to products</a></p>
    @if (loading()) {
      <p>Loading product...</p>
    } @else if (errorMessage()) {
      <p role="alert">{{ errorMessage() }}</p>
      @if (productId !== null) {
        <button type="button" (click)="loadProduct(productId)">Retry</button>
      }
    } @else if (product(); as item) {
      <article>
        <h2>{{ item.name }}</h2>
        @if (item.imageUrl && !imageFailed()) {
          <img [src]="item.imageUrl" [alt]="item.name" (error)="imageFailed.set(true)"
            style="max-width:100%; max-height:400px;" />
        } @else {
          <p>No product image available.</p>
        }
        @if (variantsError()) {
          <p role="alert">{{ variantsError() }}</p>
          <button type="button" (click)="loadVariants(item.id)">Retry options</button>
        }
        @if (variants().length > 1) {
          <label>
            Choose an option
            <select [value]="selectedVariant()?.id" (change)="selectVariant($event)">
              @for (variant of variants(); track variant.id) {
                <option [value]="variant.id">{{ variantLabel(variant) }} — {{ variant.price | money }}
                  {{ variant.stockQuantity > 0 ? '' : '(out of stock)' }}</option>
              }
            </select>
          </label>
        }
        @if (selectedVariant(); as selected) {
        <p>SKU: {{ selected.sku }}</p>
        @if (item.category; as category) {
          <p>Category: {{ category.name }}</p>
        }
        <p style="white-space:pre-line;">{{ item.description || 'No description available.' }}</p>
        <p><strong>{{ selected.price | money }}</strong></p>
        <p>{{ selected.stockQuantity > 0 ? 'In stock (' + selected.stockQuantity + ')' : 'Out of stock' }}</p>
        <section aria-label="Price history">
          <h3>
            Price history for {{ selected.parentProductId ? variantLabel(selected) : 'default option' }}
            ({{ selected.sku }})
          </h3>
          @if (priceHistoryLoading()) {
            <p>Loading price history...</p>
          }
          @if (priceHistoryError()) {
            <p role="alert">{{ priceHistoryError() }}</p>
            <button type="button" (click)="loadProductPriceHistory(selected.id)">Retry price history</button>
          }
          @if (priceHistory(); as history) {
            @if (history.points.length === 0 || history.lowestRecordedPrice === null || !history.trackingStartedAt) {
              <p>No tracked price history is available yet.</p>
            } @else {
              <p>Tracking since {{ history.trackingStartedAt | date:'mediumDate' }}.</p>
              <p>Lowest recorded price: {{ history.lowestRecordedPrice | money }}</p>
              @if (history.currentPrice === history.lowestRecordedPrice) {
                <p>This is the lowest price recorded since tracking began.</p>
              }
              @if (history.points.length > 1) {
                <svg viewBox="0 0 100 40" role="img" style="width:100%; max-width:480px; height:auto;"
                  [attr.aria-label]="'Price history chart for ' + selected.sku">
                  <polyline fill="none" stroke="currentColor" stroke-width="1.5"
                    [attr.points]="priceHistoryChartPoints(history.points)" />
                </svg>
              }
              @if (history.truncated) {
                <p>Showing the {{ history.points.length }} most recent records of {{ history.totalRecords }}.
                  Tracking began {{ history.trackingStartedAt | date:'mediumDate' }}.</p>
              }
              <ol>
                @for (point of history.points; track point.id) {
                  <li><time [attr.datetime]="point.recordedAt">{{ point.recordedAt | date:'mediumDate' }}</time>:
                    {{ point.price | money }}</li>
                }
              </ol>
            }
          }
        </section>
        @if (selected.parentProductId && selected.stockQuantity === 0) {
          <section aria-label="Variant restock alert">
            @if (auth.isAuthenticated()) {
              <button
                type="button"
                [disabled]="variantStockAlertLoading() || variantStockAlertPending()"
                (click)="toggleVariantStockAlert(item.id, selected.id)"
              >
                {{
                  variantStockAlertLoading()
                    ? 'Checking alert...'
                    : variantStockAlertPending()
                      ? 'Saving...'
                      : variantStockAlertActive()
                        ? 'Cancel alert for this option'
                        : 'Notify me for this option'
                }}
              </button>
              @if (variantStockAlertError()) {
                <p role="alert">{{ variantStockAlertError() }}</p>
              }
            } @else {
              <a routerLink="/login">Sign in for an alert when this option is restocked</a>
            }
          </section>
        }
        @if (selected.parentProductId) {
          <section aria-label="Variant price-drop alert">
            @if (auth.isAuthenticated()) {
              <p>
                {{
                  variantPriceDropAlertActive()
                    ? 'We will email you if this option drops below its saved alert price.'
                    : 'Get one email if this option drops below its price when you turn this on.'
                }}
              </p>
              <button
                type="button"
                [disabled]="variantPriceDropAlertLoading() || variantPriceDropAlertPending()"
                (click)="toggleVariantPriceDropAlert(item.id, selected.id)"
              >
                {{
                  variantPriceDropAlertLoading()
                    ? 'Checking price alert...'
                    : variantPriceDropAlertPending()
                      ? 'Saving...'
                      : variantPriceDropAlertActive()
                        ? 'Cancel price alert for this option'
                        : 'Notify me if this option drops in price'
                }}
              </button>
              @if (variantPriceDropAlertError()) {
                <p role="alert">{{ variantPriceDropAlertError() }}</p>
              }
            } @else {
              <a routerLink="/login">Sign in for an alert when this option drops in price</a>
            }
          </section>
        }
        <p>Rating: {{ item.averageRating | number:'1.1-1' }} / 5 ({{ item.reviewCount }} reviews)</p>
        <button type="button"
          [disabled]="selected.stockQuantity <= 0 || variantsLoading() || !!variantsError() || cart.loading() || cart.syncing() || cart.updating()"
          (click)="addToCart(selected)">Add to Cart</button>
        }
        @if (auth.isAuthenticated()) {
          <button type="button" [disabled]="wishlist.loading() || wishlistPending()"
            (click)="toggleWishlist(item.id)">
            {{ wishlist.isSaved(item.id) ? 'Remove from wishlist' : 'Save to wishlist' }}
          </button>
        } @else {
          <a routerLink="/login">Sign in to save to wishlist</a>
        }
        @if (wishlist.errorMessage()) {
          <p role="alert">{{ wishlist.errorMessage() }}</p>
        }
        <button type="button" (click)="comparison.toggle(item)">
          {{ comparison.contains(item.id) ? 'Remove comparison' : 'Compare' }}
        </button>
        @if (comparison.error()) { <p role="alert">{{ comparison.error() }}</p> }
      </article>
      <app-recommendations mode="together" [productIds]="[item.id]" />
      @if (auth.isAdmin()) {
        <section aria-label="Manage product options">
          <h3>Manage options</h3>
          <p>The existing product is the default option. Edit it from the catalog.</p>
          @for (variant of variants(); track variant.id) {
            @if (variant.parentProductId) {
              <p>{{ variantLabel(variant) }} ({{ variant.sku }})
                <button type="button" (click)="editingVariant.set(variant)">Edit option</button>
              </p>
            }
          }
          <form #variantForm (submit)="$event.preventDefault(); saveVariant(variantForm, sku.value, size.value, color.value, price.value, stock.value)">
            <h4>{{ editingVariant() ? 'Edit option' : 'Add option' }}</h4>
            <label>SKU <input #sku required maxlength="64" [value]="editingVariant()?.sku ?? ''" /></label>
            <label>Size <input #size maxlength="64" [value]="editingVariant()?.variantSize ?? ''" /></label>
            <label>Color <input #color maxlength="64" [value]="editingVariant()?.variantColor ?? ''" /></label>
            <label>Price <input #price required type="number" min="0" step="0.01" [value]="editingVariant()?.price ?? ''" /></label>
            <label>Stock <input #stock required type="number" min="0" step="1" [value]="editingVariant()?.stockQuantity ?? ''" /></label>
            <button type="submit" [disabled]="variantSaving() || variantsLoading() || !!variantsError()">Save option</button>
            @if (editingVariant()) {
              <button type="button" (click)="editingVariant.set(null)">Cancel edit</button>
            }
          </form>
          @if (variantSaveError()) { <p role="alert">{{ variantSaveError() }}</p> }
        </section>
      }
      <section aria-label="Product reviews">
        <h3>Customer reviews</h3>
        @if (reviewsLoading()) {
          <p>Loading reviews...</p>
        } @else if (reviewsError()) {
          <p role="alert">{{ reviewsError() }}</p>
          <button type="button" (click)="loadReviews(item.id)">Retry reviews</button>
        } @else if (reviewPage(); as page) {
          @for (review of page.reviews; track review.id) {
            <p>
              <strong>{{ review.rating }} / 5</strong>
              @if (review.verifiedPurchase) { · Verified purchase }
              <br />{{ review.reviewText }}
              <br /><small>{{ review.createdAt | date:'mediumDate' }}</small>
            </p>
          } @empty {
            <p>No approved reviews yet.</p>
          }
          @if (page.totalReviews > page.reviews.length) {
            <small>Showing {{ page.reviews.length }} of {{ page.totalReviews }} reviews.</small>
          }
        }
      </section>
      <section aria-label="Product questions and answers">
        <h3>Questions &amp; answers</h3>
        @if (questionsLoading()) {
          <p>Loading questions...</p>
        } @else if (questionsError()) {
          <p role="alert">{{ questionsError() }}</p>
          <button type="button" (click)="loadQuestions(item.id)">Retry questions</button>
        } @else {
          @for (question of questions(); track question.id) {
            <article>
              <p><strong>Q:</strong> {{ question.questionText }}</p>
              <p><strong>A:</strong> {{ question.answerText }}</p>
              <small>Answered {{ question.answeredAt | date:'mediumDate' }}</small>
            </article>
          } @empty {
            <p>No published questions yet.</p>
          }
        }
        @if (auth.isAuthenticated()) {
          <form (submit)="$event.preventDefault(); submitQuestion(questionText)">
            <label>
              Ask a question
              <textarea #questionText maxlength="1000" rows="4" required
                [disabled]="questionSubmitting()"></textarea>
            </label>
            <button type="submit" [disabled]="questionSubmitting()">
              {{ questionSubmitting() ? 'Submitting...' : 'Submit question' }}
            </button>
          </form>
        } @else {
          <p><a routerLink="/login">Sign in to ask a question</a></p>
        }
        @if (questionSubmitMessage()) { <p role="status">{{ questionSubmitMessage() }}</p> }
        @if (questionSubmitError()) { <p role="alert">{{ questionSubmitError() }}</p> }
      </section>
      @if (item.category) {
        <section aria-label="Related products">
          <h3>You may also like</h3>
          @if (relatedLoading()) {
            <p>Loading related products...</p>
          } @else if (relatedError()) {
            <p role="alert">{{ relatedError() }}</p>
            <button type="button" (click)="loadRelatedProducts(item.category!.id)">Retry recommendations</button>
          } @else if (relatedProducts().length) {
            <ul>
              @for (related of relatedProducts(); track related.id) {
                <li>
                  <a [routerLink]="['/products', related.id]">
                    @if (related.imageUrl) {
                      <img [src]="related.imageUrl" [alt]="related.name"
                        style="max-width:160px; max-height:160px;" />
                    }
                    <strong>{{ related.name }}</strong>
                  </a>
                  <p>{{ related.price | money }}</p>
                  <p>{{ related.averageRating | number:'1.1-1' }} / 5 ({{ related.reviewCount }} reviews)</p>
                </li>
              }
            </ul>
          } @else {
            <p>No other in-stock products are available in this category.</p>
          }
        </section>
      }
    }
  `,
})
export class ProductDetailComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly productService = inject(ProductService);
  private readonly reviewService = inject(ProductReviewService);
  readonly cart = inject(CartService);
  readonly wishlist = inject(WishlistService);
  readonly auth = inject(AuthService);
  readonly comparison = inject(ProductComparisonService);
  private readonly questionService = inject(ProductQuestionService);
  private readonly giftRegistryCheckout = inject(GiftRegistryCheckoutService);

  readonly product = signal<Product | null>(null);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly imageFailed = signal(false);
  readonly reviewPage = signal<ProductReviewsResponse | null>(null);
  readonly reviewsLoading = signal(false);
  readonly reviewsError = signal<string | null>(null);
  readonly wishlistPending = signal(false);
  readonly variantStockAlertActive = signal(false);
  readonly variantStockAlertLoading = signal(false);
  readonly variantStockAlertPending = signal(false);
  readonly variantStockAlertError = signal<string | null>(null);
  readonly variantPriceDropAlertActive = signal(false);
  readonly variantPriceDropAlertLoading = signal(false);
  readonly variantPriceDropAlertPending = signal(false);
  readonly variantPriceDropAlertError = signal<string | null>(null);
  readonly priceHistory = signal<ProductPriceHistory | null>(null);
  readonly priceHistoryLoading = signal(false);
  readonly priceHistoryError = signal<string | null>(null);
  readonly variants = signal<Product[]>([]);
  readonly relatedProducts = signal<Product[]>([]);
  readonly relatedLoading = signal(false);
  readonly relatedError = signal<string | null>(null);
  readonly questions = signal<ProductQuestion[]>([]);
  readonly questionsLoading = signal(false);
  readonly questionsError = signal<string | null>(null);
  readonly questionSubmitting = signal(false);
  readonly questionSubmitMessage = signal<string | null>(null);
  readonly questionSubmitError = signal<string | null>(null);
  readonly selectedVariant = signal<Product | null>(null);
  readonly variantsLoading = signal(false);
  readonly variantsError = signal<string | null>(null);
  readonly editingVariant = signal<Product | null>(null);
  readonly variantSaving = signal(false);
  readonly variantSaveError = signal<string | null>(null);
  productId: number | null = null;
  private routeSubscription: Subscription | null = null;
  private productSubscription: Subscription | null = null;
  private reviewSubscription: Subscription | null = null;
  private variantsSubscription: Subscription | null = null;
  private relatedSubscription: Subscription | null = null;
  private questionSubscription: Subscription | null = null;
  private questionSubmitSubscription: Subscription | null = null;
  private variantSaveSubscription: Subscription | null = null;
  private variantStockAlertSubscription: Subscription | null = null;
  private variantStockAlertUpdateSubscription: Subscription | null = null;
  private variantPriceDropAlertSubscription: Subscription | null = null;
  private variantPriceDropAlertUpdateSubscription: Subscription | null = null;
  private priceHistorySubscription: Subscription | null = null;
  private preferredVariantId: number | null = null;

  ngOnInit(): void {
    this.routeSubscription = this.route.paramMap.subscribe((params) => {
      const rawId = params.get('id') ?? '';
      const id = Number(rawId);
      if (!/^[1-9]\d*$/.test(rawId) || !Number.isSafeInteger(id)) {
        this.productSubscription?.unsubscribe();
        this.reviewSubscription?.unsubscribe();
        this.variantsSubscription?.unsubscribe();
        this.relatedSubscription?.unsubscribe();
        this.questionSubscription?.unsubscribe();
        this.questionSubmitSubscription?.unsubscribe();
        this.variantSaveSubscription?.unsubscribe();
        this.variantStockAlertSubscription?.unsubscribe();
        this.variantStockAlertUpdateSubscription?.unsubscribe();
        this.variantPriceDropAlertSubscription?.unsubscribe();
        this.variantPriceDropAlertUpdateSubscription?.unsubscribe();
        this.priceHistorySubscription?.unsubscribe();
        this.productId = null;
        this.product.set(null);
        this.loading.set(false);
        this.errorMessage.set('Invalid product.');
        return;
      }
      this.loadProduct(id);
    });
  }

  ngOnDestroy(): void {
    this.routeSubscription?.unsubscribe();
    this.productSubscription?.unsubscribe();
    this.reviewSubscription?.unsubscribe();
    this.variantsSubscription?.unsubscribe();
    this.relatedSubscription?.unsubscribe();
    this.questionSubscription?.unsubscribe();
    this.questionSubmitSubscription?.unsubscribe();
    this.variantSaveSubscription?.unsubscribe();
    this.variantStockAlertSubscription?.unsubscribe();
    this.variantStockAlertUpdateSubscription?.unsubscribe();
    this.variantPriceDropAlertSubscription?.unsubscribe();
    this.variantPriceDropAlertUpdateSubscription?.unsubscribe();
    this.priceHistorySubscription?.unsubscribe();
  }

  loadProduct(id: number): void {
    this.productSubscription?.unsubscribe();
    this.reviewSubscription?.unsubscribe();
    this.variantsSubscription?.unsubscribe();
    this.relatedSubscription?.unsubscribe();
    this.questionSubscription?.unsubscribe();
    this.questionSubmitSubscription?.unsubscribe();
    this.variantSaveSubscription?.unsubscribe();
    this.variantStockAlertSubscription?.unsubscribe();
    this.variantStockAlertUpdateSubscription?.unsubscribe();
    this.variantPriceDropAlertSubscription?.unsubscribe();
    this.variantPriceDropAlertUpdateSubscription?.unsubscribe();
    this.priceHistorySubscription?.unsubscribe();
    this.productId = id;
    this.preferredVariantId = id;
    this.product.set(null);
    this.variants.set([]);
    this.relatedProducts.set([]);
    this.relatedLoading.set(false);
    this.relatedError.set(null);
    this.questions.set([]);
    this.questionsLoading.set(false);
    this.questionsError.set(null);
    this.questionSubmitting.set(false);
    this.questionSubmitMessage.set(null);
    this.questionSubmitError.set(null);
    this.selectedVariant.set(null);
    this.editingVariant.set(null);
    this.variantSaving.set(false);
    this.variantSaveError.set(null);
    this.variantStockAlertActive.set(false);
    this.variantStockAlertLoading.set(false);
    this.variantStockAlertPending.set(false);
    this.variantStockAlertError.set(null);
    this.variantPriceDropAlertActive.set(false);
    this.variantPriceDropAlertLoading.set(false);
    this.variantPriceDropAlertPending.set(false);
    this.variantPriceDropAlertError.set(null);
    this.priceHistory.set(null);
    this.priceHistoryLoading.set(false);
    this.priceHistoryError.set(null);
    this.variantsError.set(null);
    this.variantsLoading.set(false);
    this.reviewPage.set(null);
    this.errorMessage.set(null);
    this.imageFailed.set(false);
    this.loading.set(true);
    this.productSubscription = this.productService.getProduct(id).pipe(
      switchMap((product) => product.parentProductId
        ? this.productService.getProduct(product.parentProductId)
        : of(product)),
    ).subscribe({
      next: (product) => {
        this.productId = product.id;
        this.product.set(product);
        this.selectedVariant.set(product);
        this.variants.set([product]);
        this.loading.set(false);
        this.loadReviews(product.id);
        this.loadQuestions(product.id);
        if (product.category) this.loadRelatedProducts(product.category.id);
        if (product.hasVariants || this.auth.isAdmin()) this.loadVariants(product.id);
        else this.loadProductPriceHistory(product.id);
      },
      error: (error) => {
        this.loading.set(false);
        this.errorMessage.set(error.status === 404 ? 'Product not found.' : 'Could not load product.');
      },
    });
  }

  addToCart(selected: Product): void {
    const productFamilyId = this.product()?.id;
    const claims = productFamilyId === undefined
      ? []
      : this.giftRegistryCheckout.stagedClaims(productFamilyId);
    if (productFamilyId === undefined || claims.length === 0) {
      this.cart.addProduct(selected);
      return;
    }

    this.cart.addProduct(
      selected,
      claims.reduce((total, claim) => total + claim.quantity, 0),
    );
    for (const claim of claims) {
      this.giftRegistryCheckout.queueClaim(claim.token, selected.id, claim.quantity);
    }
    this.giftRegistryCheckout.clearStagedClaims(productFamilyId, claims);
  }

  loadQuestions(productId: number): void {
    this.questionSubscription?.unsubscribe();
    this.questionsLoading.set(true);
    this.questionsError.set(null);
    this.questionSubscription = this.questionService.getProductQuestions(productId).subscribe({
      next: questions => {
        this.questions.set(questions);
        this.questionsLoading.set(false);
      },
      error: () => {
        this.questionsLoading.set(false);
        this.questionsError.set('Could not load product questions.');
      },
    });
  }

  submitQuestion(input: HTMLTextAreaElement): void {
    const productId = this.product()?.id;
    const questionText = input.value.trim();
    if (productId === undefined || !questionText || this.questionSubmitting()) return;
    this.questionSubmitting.set(true);
    this.questionSubmitError.set(null);
    this.questionSubmitMessage.set(null);
    this.questionSubmitSubscription = this.questionService.submitQuestion(productId, questionText).subscribe({
      next: () => {
        input.value = '';
        this.questionSubmitting.set(false);
        this.questionSubmitMessage.set('Your question was submitted for review. It will appear after an admin publishes an answer.');
      },
      error: () => {
        this.questionSubmitting.set(false);
        this.questionSubmitError.set('Could not submit your question. Please try again.');
      },
    });
  }

  loadRelatedProducts(categoryId: number): void {
    const currentProductId = this.product()?.id;
    if (currentProductId === undefined) return;
    this.relatedSubscription?.unsubscribe();
    this.relatedProducts.set([]);
    this.relatedLoading.set(true);
    this.relatedError.set(null);
    this.relatedSubscription = this.productService.searchProducts({
      q: '',
      inStock: true,
      categoryId,
      sort: 'name_asc',
      page: 0,
      size: 20,
    }).subscribe({
      next: (page) => {
        this.relatedProducts.set(page.products
          .filter((candidate) => candidate.id !== currentProductId
            && (candidate.totalStock ?? candidate.stockQuantity) > 0)
          .sort((a, b) => b.averageRating - a.averageRating
            || b.reviewCount - a.reviewCount
            || a.name.localeCompare(b.name))
          .slice(0, 4));
        this.relatedLoading.set(false);
      },
      error: () => {
        this.relatedLoading.set(false);
        this.relatedError.set('Could not load related products.');
      },
    });
  }

  loadVariants(id: number): void {
    this.variantsSubscription?.unsubscribe();
    this.variantsLoading.set(true);
    this.variantsError.set(null);
    this.variantsSubscription = this.productService.getVariants(id).subscribe({
      next: (variants) => {
        this.variants.set(variants);
        const selectedId = this.preferredVariantId ?? this.selectedVariant()?.id;
        this.preferredVariantId = null;
        this.selectedVariant.set(variants.find((variant) => variant.id === selectedId) ?? variants[0] ?? null);
        this.variantsLoading.set(false);
        this.loadProductPriceHistory(this.selectedVariant()?.id ?? id);
        this.loadVariantStockAlert();
        this.loadVariantPriceDropAlert();
      },
      error: () => {
        this.variantsLoading.set(false);
        this.variantsError.set('Could not load product options.');
        this.loadProductPriceHistory(id);
      },
    });
  }

  selectVariant(event: Event): void {
    const id = Number((event.target as HTMLSelectElement).value);
    this.selectedVariant.set(this.variants().find((variant) => variant.id === id) ?? null);
    if (this.selectedVariant()) this.loadProductPriceHistory(id);
    this.loadVariantStockAlert();
    this.loadVariantPriceDropAlert();
  }

  loadProductPriceHistory(productId: number): void {
    this.priceHistorySubscription?.unsubscribe();
    this.priceHistory.set(null);
    this.priceHistoryError.set(null);
    this.priceHistoryLoading.set(true);
    this.priceHistorySubscription = this.productService.getPriceHistory(productId).subscribe({
      next: (history) => {
        this.priceHistory.set(history);
        this.priceHistoryLoading.set(false);
      },
      error: () => {
        this.priceHistoryError.set('Could not load price history.');
        this.priceHistoryLoading.set(false);
      },
    });
  }

  priceHistoryChartPoints(points: ProductPriceHistoryPoint[]): string {
    if (points.length < 2) return '';
    const prices = points.map((point) => point.price);
    const minimum = Math.min(...prices);
    const range = Math.max(...prices) - minimum || 1;
    return points.map((point, index) => {
      const x = index * 100 / (points.length - 1);
      const y = 36 - (point.price - minimum) / range * 32;
      return `${x.toFixed(2)},${y.toFixed(2)}`;
    }).join(' ');
  }

  loadVariantPriceDropAlert(): void {
    this.variantPriceDropAlertSubscription?.unsubscribe();
    this.variantPriceDropAlertActive.set(false);
    this.variantPriceDropAlertError.set(null);
    const rootId = this.product()?.id;
    const selected = this.selectedVariant();
    if (!this.auth.isAuthenticated() || rootId === undefined || !selected?.parentProductId) {
      this.variantPriceDropAlertLoading.set(false);
      return;
    }

    this.variantPriceDropAlertLoading.set(true);
    this.variantPriceDropAlertSubscription = this.wishlist
      .getVariantPriceDropAlert(rootId, selected.id)
      .subscribe({
        next: (status) => {
          this.variantPriceDropAlertActive.set(status.notifyOnPriceDrop);
          this.variantPriceDropAlertLoading.set(false);
        },
        error: () => {
          this.variantPriceDropAlertError.set('Could not load this option\'s price-alert status.');
          this.variantPriceDropAlertLoading.set(false);
        },
      });
  }

  toggleVariantPriceDropAlert(productId: number, variantId: number): void {
    this.variantPriceDropAlertPending.set(true);
    this.variantPriceDropAlertError.set(null);
    this.variantPriceDropAlertUpdateSubscription?.unsubscribe();
    this.variantPriceDropAlertUpdateSubscription = this.wishlist
      .setVariantPriceDropAlert(productId, variantId, !this.variantPriceDropAlertActive())
      .subscribe({
        next: (status) => {
          if (this.selectedVariant()?.id === variantId) {
            this.variantPriceDropAlertActive.set(status.notifyOnPriceDrop);
          }
          this.variantPriceDropAlertPending.set(false);
        },
        error: () => {
          if (this.selectedVariant()?.id === variantId) {
            this.variantPriceDropAlertError.set('Could not update this option\'s price alert.');
          }
          this.variantPriceDropAlertPending.set(false);
        },
      });
  }

  loadVariantStockAlert(): void {
    this.variantStockAlertSubscription?.unsubscribe();
    this.variantStockAlertActive.set(false);
    this.variantStockAlertError.set(null);
    const rootId = this.product()?.id;
    const selected = this.selectedVariant();
    if (!this.auth.isAuthenticated() || rootId === undefined || !selected?.parentProductId) {
      this.variantStockAlertLoading.set(false);
      return;
    }

    this.variantStockAlertLoading.set(true);
    this.variantStockAlertSubscription = this.wishlist
      .getVariantStockAlert(rootId, selected.id)
      .subscribe({
        next: (status) => {
          this.variantStockAlertActive.set(status.notifyWhenAvailable);
          this.variantStockAlertLoading.set(false);
        },
        error: () => {
          this.variantStockAlertError.set('Could not load this option\'s alert status.');
          this.variantStockAlertLoading.set(false);
        },
      });
  }

  toggleVariantStockAlert(productId: number, variantId: number): void {
    this.variantStockAlertPending.set(true);
    this.variantStockAlertError.set(null);
    this.variantStockAlertUpdateSubscription?.unsubscribe();
    this.variantStockAlertUpdateSubscription = this.wishlist
      .setVariantStockAlert(productId, variantId, !this.variantStockAlertActive())
      .subscribe({
        next: (status) => {
          if (this.selectedVariant()?.id === variantId) {
            this.variantStockAlertActive.set(status.notifyWhenAvailable);
          }
          this.variantStockAlertPending.set(false);
        },
        error: () => {
          if (this.selectedVariant()?.id === variantId) {
            this.variantStockAlertError.set('Could not update this option\'s restock alert.');
          }
          this.variantStockAlertPending.set(false);
        },
      });
  }

  variantLabel(variant: Product): string {
    return [variant.variantSize && `Size: ${variant.variantSize}`, variant.variantColor && `Color: ${variant.variantColor}`]
      .filter(Boolean).join(', ') || 'Default';
  }

  saveVariant(form: HTMLFormElement, sku: string, size: string, color: string, price: string, stock: string): void {
    const id = this.productId;
    if (id === null || this.variantSaving()) return;
    if (!size.trim() && !color.trim()) {
      this.variantSaveError.set('Enter a size or color.');
      return;
    }
    this.variantSaving.set(true);
    this.variantSaveError.set(null);
    const payload = { sku: sku.trim(), size: size.trim(), color: color.trim(), price: Number(price), stockQuantity: Number(stock) };
    const editing = this.editingVariant();
    const request = editing
      ? this.productService.updateVariant(id, editing.id, payload)
      : this.productService.createVariant(id, payload);
    this.variantSaveSubscription = request.subscribe({
      next: () => {
        this.variantSaving.set(false);
        this.editingVariant.set(null);
        form.reset();
        this.loadVariants(id);
      },
      error: (error) => {
        this.variantSaving.set(false);
        this.variantSaveError.set(error.error?.message || 'Could not save product option.');
      },
    });
  }

  loadReviews(id: number): void {
    this.reviewSubscription?.unsubscribe();
    this.reviewsLoading.set(true);
    this.reviewsError.set(null);
    this.reviewSubscription = this.reviewService.getProductReviews(id).subscribe({
      next: (page) => {
        this.reviewPage.set(page);
        this.reviewsLoading.set(false);
      },
      error: () => {
        this.reviewsError.set('Could not load product reviews.');
        this.reviewsLoading.set(false);
      },
    });
  }

  toggleWishlist(productId: number): void {
    this.wishlistPending.set(true);
    const request: Observable<unknown> = this.wishlist.isSaved(productId)
      ? this.wishlist.removeProduct(productId)
      : this.wishlist.addProduct(productId);
    request.subscribe({
      next: () => this.wishlistPending.set(false),
      error: () => this.wishlistPending.set(false),
    });
  }
}
