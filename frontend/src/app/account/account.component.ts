import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AccountService } from '../services/account.service';
import { AuthService } from '../auth/auth.service';
import { RecommendationsComponent } from '../catalog/recommendations.component';
import {
  AbandonedCartPreferences, AccountProfile, ShipmentNotificationPreferences,
} from '../models/account.model';

@Component({
  selector: 'app-account',
  standalone: true,
  imports: [DatePipe, FormsModule, RecommendationsComponent],
  template: `
    <h2>Account</h2>
    <app-recommendations mode="personalized" />
    @if (error()) { <p role="alert" style="color:#b91c1c;">{{ error() }}</p> }
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (profile(); as account) {
      <p>Email: {{ account.email }} ({{ account.emailVerified ? 'verified' : 'not yet verified' }})</p>
      @if (!account.emailVerified) {
        <p>Confirm a guest order claim from its emailed link to verify this email address.</p>
      }
      <p>Account type: {{ account.role }}</p>
      <p>Member since: {{ account.createdAt | date:'mediumDate' }}</p>

      <h3>Profile</h3>
      <form (ngSubmit)="saveProfile()" style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
        <label>
          Name
          <input name="displayName" [(ngModel)]="displayName" maxlength="100" required />
        </label>
        <button type="submit" [disabled]="saving()">Save profile</button>
      </form>

      <h3>Shipment email preferences</h3>
      <p>These settings affect optional shipment alerts only. Essential order and payment updates are not affected.</p>
      @if (preferencesError()) { <p role="alert" style="color:#b91c1c;">{{ preferencesError() }}</p> }
      @if (preferencesMessage()) { <p role="status">{{ preferencesMessage() }}</p> }
      @if (preferencesLoading()) {
        <p>Loading shipment email preferences...</p>
      } @else if (preferencesLoaded()) {
        <form (ngSubmit)="saveShipmentNotificationPreferences()"
          style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
          <label>
            <input type="checkbox" name="outForDeliveryEmails" [(ngModel)]="outForDeliveryEmails"
              [disabled]="preferencesSaving()" />
            Out-for-delivery alerts
          </label>
          <label>
            <input type="checkbox" name="deliveryExceptionEmails" [(ngModel)]="deliveryExceptionEmails"
              [disabled]="preferencesSaving()" />
            Delivery-exception alerts
          </label>
          <label>
            <input type="checkbox" name="deliveryExceptionResolutionEmails" [(ngModel)]="deliveryExceptionResolutionEmails"
              [disabled]="preferencesSaving()" />
            Delivery-exception resolution updates
          </label>
          <label>
            <input type="checkbox" name="estimatedDeliveryEmails" [(ngModel)]="estimatedDeliveryEmails"
              [disabled]="preferencesSaving()" />
            Estimated delivery date updates
          </label>
          <button type="submit" [disabled]="preferencesSaving()">Save shipment email preferences</button>
        </form>
      } @else {
        <button type="button" (click)="loadShipmentNotificationPreferences()">Retry loading preferences</button>
      }

      <h3>Abandoned-cart email reminders</h3>
      <p>When enabled, we send one reminder after the configured delay. Reminders are sent only to verified email
        addresses and stop when you change or check out your cart.</p>
      @if (cartReminderError()) { <p role="alert" style="color:#b91c1c;">{{ cartReminderError() }}</p> }
      @if (cartReminderMessage()) { <p role="status">{{ cartReminderMessage() }}</p> }
      @if (cartReminderLoading()) {
        <p>Loading abandoned-cart preferences...</p>
      } @else if (cartReminderLoaded()) {
        <form (ngSubmit)="saveAbandonedCartPreferences()"
          style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
          <label>
            <input type="checkbox" name="abandonedCartEmails" [(ngModel)]="abandonedCartEmails"
              [disabled]="cartReminderSaving()" />
            Send me abandoned-cart reminders
          </label>
          <button type="submit" [disabled]="cartReminderSaving()">Save reminder preference</button>
        </form>
      } @else {
        <button type="button" (click)="loadAbandonedCartPreferences()">Retry loading preference</button>
      }

      <h3>Change password</h3>
      <form (ngSubmit)="changePassword()" style="display:flex; flex-direction:column; gap:10px; max-width:360px;">
        <label>
          Current password
          <input type="password" name="currentPassword" [(ngModel)]="currentPassword" required />
        </label>
        <label>
          New password (at least 8 characters)
          <input type="password" name="newPassword" [(ngModel)]="newPassword" minlength="8" maxlength="100" required />
        </label>
        <label>
          Confirm new password
          <input type="password" name="confirmPassword" [(ngModel)]="confirmPassword" required />
        </label>
        <button type="submit" [disabled]="saving()">Change password</button>
      </form>
    }
  `,
})
export class AccountComponent implements OnInit {
  private readonly accountService = inject(AccountService);
  private readonly auth = inject(AuthService);
  readonly profile = signal<AccountProfile | null>(null);
  displayName = '';
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);
  readonly saving = signal(false);
  readonly preferencesLoading = signal(true);
  readonly preferencesLoaded = signal(false);
  readonly preferencesSaving = signal(false);
  readonly preferencesError = signal<string | null>(null);
  readonly preferencesMessage = signal<string | null>(null);
  readonly cartReminderLoading = signal(true);
  readonly cartReminderLoaded = signal(false);
  readonly cartReminderSaving = signal(false);
  readonly cartReminderError = signal<string | null>(null);
  readonly cartReminderMessage = signal<string | null>(null);
  outForDeliveryEmails = true;
  deliveryExceptionEmails = true;
  deliveryExceptionResolutionEmails = true;
  estimatedDeliveryEmails = true;
  abandonedCartEmails = false;
  currentPassword = '';
  newPassword = '';
  confirmPassword = '';
  ngOnInit(): void {
    this.loadProfile();
    this.loadShipmentNotificationPreferences();
    this.loadAbandonedCartPreferences();
  }

  saveShipmentNotificationPreferences(): void {
    this.preferencesSaving.set(true);
    this.preferencesError.set(null);
    this.preferencesMessage.set(null);
    const request: ShipmentNotificationPreferences = {
      outForDeliveryEmails: this.outForDeliveryEmails,
      deliveryExceptionEmails: this.deliveryExceptionEmails,
      deliveryExceptionResolutionEmails: this.deliveryExceptionResolutionEmails,
      estimatedDeliveryEmails: this.estimatedDeliveryEmails,
    };
    this.accountService.updateShipmentNotificationPreferences(request).subscribe({
      next: preferences => {
        this.setShipmentNotificationPreferences(preferences);
        this.preferencesMessage.set('Shipment email preferences saved.');
        this.preferencesSaving.set(false);
      },
      error: error => {
        this.preferencesError.set(error.error?.message ?? 'Could not save shipment email preferences.');
        this.preferencesSaving.set(false);
      },
    });
  }

  saveProfile(): void {
    this.saving.set(true);
    this.clearFeedback();
    this.accountService.updateProfile(this.displayName).subscribe({
      next: profile => {
        this.profile.set(profile);
        this.displayName = profile.displayName;
        this.message.set('Profile updated.');
        this.saving.set(false);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not update your profile.');
        this.saving.set(false);
      },
    });
  }

  saveAbandonedCartPreferences(): void {
    this.cartReminderSaving.set(true);
    this.cartReminderError.set(null);
    this.cartReminderMessage.set(null);
    this.accountService.updateAbandonedCartPreferences(this.abandonedCartEmails).subscribe({
      next: preferences => {
        this.setAbandonedCartPreferences(preferences);
        this.cartReminderMessage.set('Abandoned-cart reminder preference saved.');
        this.cartReminderSaving.set(false);
      },
      error: error => {
        this.cartReminderError.set(error.error?.message ?? 'Could not save this reminder preference.');
        this.cartReminderSaving.set(false);
      },
    });
  }

  changePassword(): void {
    this.clearFeedback();
    if (this.newPassword !== this.confirmPassword) {
      this.error.set('The new passwords do not match.');
      return;
    }
    this.saving.set(true);
    this.accountService.changePassword(this.currentPassword, this.newPassword).subscribe({
      next: response => {
        this.auth.acceptAuthResponse(response);
        this.currentPassword = '';
        this.newPassword = '';
        this.confirmPassword = '';
        this.message.set('Password changed. Other active sessions have been signed out.');
        this.saving.set(false);
      },
      error: error => {
        this.error.set(error.error?.message ?? 'Could not change your password.');
        this.saving.set(false);
      },
    });
  }

  private loadProfile(): void {
    this.accountService.getProfile().subscribe({
      next: profile => {
        this.profile.set(profile);
        this.displayName = profile.displayName;
      },
      error: error => this.error.set(error.error?.message ?? 'Could not load your account.'),
    });
  }

  loadShipmentNotificationPreferences(): void {
    this.preferencesLoading.set(true);
    this.preferencesError.set(null);
    this.accountService.getShipmentNotificationPreferences().subscribe({
      next: preferences => {
        this.setShipmentNotificationPreferences(preferences);
        this.preferencesLoaded.set(true);
        this.preferencesLoading.set(false);
      },
      error: error => {
        this.preferencesError.set(error.error?.message ?? 'Could not load shipment email preferences.');
        this.preferencesLoading.set(false);
      },
    });
  }

  loadAbandonedCartPreferences(): void {
    this.cartReminderLoading.set(true);
    this.cartReminderError.set(null);
    this.accountService.getAbandonedCartPreferences().subscribe({
      next: preferences => {
        this.setAbandonedCartPreferences(preferences);
        this.cartReminderLoaded.set(true);
        this.cartReminderLoading.set(false);
      },
      error: error => {
        this.cartReminderError.set(error.error?.message ?? 'Could not load this reminder preference.');
        this.cartReminderLoading.set(false);
      },
    });
  }

  private setShipmentNotificationPreferences(preferences: ShipmentNotificationPreferences): void {
    this.outForDeliveryEmails = preferences.outForDeliveryEmails;
    this.deliveryExceptionEmails = preferences.deliveryExceptionEmails;
    this.deliveryExceptionResolutionEmails = preferences.deliveryExceptionResolutionEmails;
    this.estimatedDeliveryEmails = preferences.estimatedDeliveryEmails;
  }

  private setAbandonedCartPreferences(preferences: AbandonedCartPreferences): void {
    this.abandonedCartEmails = preferences.enabled;
  }

  private clearFeedback(): void {
    this.error.set(null);
    this.message.set(null);
  }
}
