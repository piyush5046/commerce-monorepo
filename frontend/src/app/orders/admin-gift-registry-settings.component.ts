import { Component, inject, OnInit, signal } from '@angular/core';
import {
  AdminGiftRegistrySettingsService,
  GiftRegistrySettings,
} from '../services/admin-gift-registry-settings.service';

@Component({
  selector: 'app-admin-gift-registry-settings',
  standalone: true,
  template: `
    <h2>Gift registry settings</h2>
    <p>Choose how long an unclaimed reservation can hold a gift before it becomes available again.</p>
    <p>Changes apply to new reservations. Existing reservation expiry times are unchanged.</p>
    @if (message()) {
      <p role="status">{{ message() }}</p>
    }
    @if (error()) {
      <p role="alert">{{ error() }}</p>
    }
    @if (loading()) {
      <p>Loading gift registry settings...</p>
    } @else if (settings(); as current) {
      <form (submit)="$event.preventDefault(); save(holdHours.valueAsNumber)">
        <label>
          Reservation hold duration (hours)
          <input
            #holdHours
            type="number"
            min="1"
            max="720"
            step="1"
            required
            [value]="current.reservationHoldHours"
          />
        </label>
        <button type="submit" [disabled]="saving()">
          {{ saving() ? 'Saving...' : 'Save duration' }}
        </button>
      </form>
    } @else if (loadFailed()) {
      <button type="button" (click)="load()">Retry loading settings</button>
    }
  `,
})
export class AdminGiftRegistrySettingsComponent implements OnInit {
  private readonly service = inject(AdminGiftRegistrySettingsService);
  readonly settings = signal<GiftRegistrySettings | null>(null);
  readonly loading = signal(false);
  readonly saving = signal(false);
  readonly loadFailed = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.error.set(null);
    this.service.getSettings().subscribe({
      next: (settings) => {
        this.settings.set(settings);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.loadFailed.set(true);
        this.error.set('Could not load gift registry settings.');
      },
    });
  }

  save(hours: number): void {
    if (!Number.isInteger(hours) || hours < 1 || hours > 720) {
      this.error.set('Enter a whole number between 1 and 720 hours.');
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.message.set(null);
    this.service.updateSettings(hours).subscribe({
      next: (settings) => {
        this.settings.set(settings);
        this.saving.set(false);
        this.message.set('Reservation hold duration saved.');
      },
      error: () => {
        this.saving.set(false);
        this.error.set('Could not save gift registry settings.');
      },
    });
  }
}
