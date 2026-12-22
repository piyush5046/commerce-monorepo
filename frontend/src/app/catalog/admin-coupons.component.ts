import { DatePipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Coupon } from '../models/order.model';
import { AdminCouponService } from '../services/admin-coupon.service';

@Component({
  selector: 'app-admin-coupons',
  standalone: true,
  imports: [MoneyPipe, DatePipe, ReactiveFormsModule],
  template: `
    <h2>Coupon management</h2>
    @if (message()) {
      <p role="status">{{ message() }}</p>
    }
    @if (error()) {
      <p role="alert" style="color:#b91c1c;">{{ error() }}</p>
    }

    <form
      [formGroup]="form"
      (ngSubmit)="create()"
      style="display:flex; gap:8px; flex-wrap:wrap; margin-bottom:16px;"
    >
      <input type="text" placeholder="Coupon code" maxlength="32" formControlName="code" />
      <select formControlName="type">
        <option value="PERCENTAGE">Percentage</option>
        <option value="FIXED_AMOUNT">Fixed amount</option>
      </select>
      <input type="number" min="0.01" step="0.01" placeholder="Discount value" formControlName="value" />
      <label>
        Expires
        <input type="datetime-local" formControlName="expiresAt" />
      </label>
      <input
        type="number"
        min="1"
        step="1"
        placeholder="Maximum redemptions"
        formControlName="maxRedemptions"
      />
      <button type="submit" [disabled]="form.invalid || saving()">
        {{ saving() ? 'Creating...' : 'Create coupon' }}
      </button>
    </form>

    <table border="1" cellpadding="8">
      <thead>
        <tr>
          <th>Code</th>
          <th>Discount</th>
          <th>Expires</th>
          <th>Redemptions</th>
          <th>Status</th>
          <th></th>
        </tr>
      </thead>
      <tbody>
        @for (coupon of coupons(); track coupon.id) {
          <tr>
            <td>{{ coupon.code }}</td>
            <td>
              @if (coupon.type === 'PERCENTAGE') {
                {{ coupon.value }}%
              } @else {
                {{ coupon.value | money }}
              }
            </td>
            <td>{{ coupon.expiresAt ? (coupon.expiresAt | date:'short') : 'Never' }}</td>
            <td>{{ coupon.redemptionCount }} / {{ coupon.maxRedemptions ?? 'Unlimited' }}</td>
            <td>{{ coupon.active ? 'Active' : 'Inactive' }}</td>
            <td>
              <button type="button" (click)="toggle(coupon)">
                {{ coupon.active ? 'Deactivate' : 'Activate' }}
              </button>
            </td>
          </tr>
        } @empty {
          <tr>
            <td colspan="6">No coupons created.</td>
          </tr>
        }
      </tbody>
    </table>
  `,
})
export class AdminCouponsComponent implements OnInit {
  private readonly couponService = inject(AdminCouponService);
  private readonly formBuilder = inject(FormBuilder);
  readonly coupons = signal<Coupon[]>([]);
  readonly message = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly saving = signal(false);
  readonly form = this.formBuilder.nonNullable.group({
    code: [
      '',
      [
        Validators.required,
        Validators.minLength(3),
        Validators.maxLength(32),
        Validators.pattern(/^[A-Za-z0-9_-]+$/),
      ],
    ],
    type: ['PERCENTAGE' as Coupon['type']],
    value: [10, [Validators.required, Validators.min(0.01)]],
    expiresAt: [''],
    maxRedemptions: [''],
  });

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.couponService.getCoupons().subscribe({
      next: (coupons) => this.coupons.set(coupons),
      error: (error) => this.error.set(error.error?.message ?? 'Could not load coupons.'),
    });
  }

  create(): void {
    if (this.form.invalid) return;
    const form = this.form.getRawValue();
    this.saving.set(true);
    this.message.set(null);
    this.error.set(null);
    this.couponService
      .createCoupon({
        code: form.code.trim().toUpperCase(),
        type: form.type,
        value: form.value,
        expiresAt: form.expiresAt ? new Date(form.expiresAt).toISOString() : null,
        maxRedemptions: form.maxRedemptions ? Number(form.maxRedemptions) : null,
      })
      .subscribe({
        next: (coupon) => {
          this.saving.set(false);
          this.message.set(`Coupon ${coupon.code} created.`);
          this.form.reset({
            code: '',
            type: 'PERCENTAGE',
            value: 10,
            expiresAt: '',
            maxRedemptions: '',
          });
          this.reload();
        },
        error: (error) => {
          this.saving.set(false);
          this.error.set(error.error?.message ?? 'Could not create coupon.');
        },
      });
  }

  toggle(coupon: Coupon): void {
    this.message.set(null);
    this.error.set(null);
    this.couponService.setActive(coupon.id, !coupon.active).subscribe({
      next: () => this.reload(),
      error: (error) => this.error.set(error.error?.message ?? 'Could not update coupon.'),
    });
  }
}
