import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ShippingAddress, ShippingAddressInput } from '../models/shipping-address.model';
import { ShippingAddressService } from '../services/shipping-address.service';

const emptyAddress = (): ShippingAddressInput => ({
  label: '',
  recipientName: '',
  phone: '',
  addressLine1: '',
  addressLine2: '',
  city: '',
  region: '',
  postalCode: '',
  country: '',
  defaultAddress: false,
});

@Component({
  selector: 'app-shipping-addresses',
  standalone: true,
  imports: [FormsModule],
  template: `
    <h2>Shipping Addresses</h2>

    @if (errorMessage()) {
      <p style="color:#b91c1c;">{{ errorMessage() }}</p>
    }

    @if (addresses().length > 0) {
      <ul>
        @for (address of addresses(); track address.id) {
          <li style="margin-bottom:16px;">
            <strong>{{ address.label }}</strong>
            @if (address.defaultAddress) { <span> (Default)</span> }
            <div>{{ address.recipientName }} · {{ address.phone }}</div>
            <div>{{ address.addressLine1 }}@if (address.addressLine2) {, {{ address.addressLine2 }}}</div>
            <div>{{ address.city }}, {{ address.region }} {{ address.postalCode }}, {{ address.country }}</div>
            <button type="button" (click)="edit(address)">Edit</button>
            @if (!address.defaultAddress) {
              <button type="button" (click)="setDefault(address.id)">Set as default</button>
            }
            <button type="button" (click)="deleteAddress(address.id)">Delete</button>
          </li>
        }
      </ul>
    } @else if (!loading()) {
      <p>No saved addresses yet.</p>
    }

    <h3>{{ editingId() === null ? 'Add an address' : 'Edit address' }}</h3>
    <form (ngSubmit)="save()" style="display:grid; gap:10px; max-width:420px;">
      <label>Label <input name="label" [(ngModel)]="form.label" maxlength="50" required /></label>
      <label>Recipient name <input name="recipientName" [(ngModel)]="form.recipientName" maxlength="120" required /></label>
      <label>Phone <input name="phone" type="tel" [(ngModel)]="form.phone" maxlength="40" required /></label>
      <label>Address line 1 <input name="addressLine1" [(ngModel)]="form.addressLine1" maxlength="255" required /></label>
      <label>Address line 2 <input name="addressLine2" [(ngModel)]="form.addressLine2" maxlength="255" /></label>
      <label>City <input name="city" [(ngModel)]="form.city" maxlength="120" required /></label>
      <label>State / region <input name="region" [(ngModel)]="form.region" maxlength="120" required /></label>
      <label>Postal code <input name="postalCode" [(ngModel)]="form.postalCode" maxlength="32" required /></label>
      <label>Country <input name="country" [(ngModel)]="form.country" maxlength="120" required /></label>
      <label>
        <input type="checkbox" name="defaultAddress" [(ngModel)]="form.defaultAddress" />
        Set as default
      </label>
      <div>
        <button type="submit" [disabled]="saving()">
          {{ saving() ? 'Saving...' : (editingId() === null ? 'Add address' : 'Save changes') }}
        </button>
        @if (editingId() !== null) {
          <button type="button" (click)="cancelEdit()">Cancel</button>
        }
      </div>
    </form>
  `,
})
export class ShippingAddressesComponent implements OnInit {
  private readonly addressService = inject(ShippingAddressService);
  readonly addresses = signal<ShippingAddress[]>([]);
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly errorMessage = signal<string | null>(null);
  form = emptyAddress();

  ngOnInit(): void {
    this.reload();
  }

  edit(address: ShippingAddress): void {
    this.editingId.set(address.id);
    this.form = {
      label: address.label,
      recipientName: address.recipientName,
      phone: address.phone,
      addressLine1: address.addressLine1,
      addressLine2: address.addressLine2 ?? '',
      city: address.city,
      region: address.region,
      postalCode: address.postalCode,
      country: address.country,
      defaultAddress: address.defaultAddress,
    };
  }

  cancelEdit(): void {
    this.editingId.set(null);
    this.form = emptyAddress();
  }

  save(): void {
    this.saving.set(true);
    this.errorMessage.set(null);
    const editingId = this.editingId();
    const request = editingId === null
      ? this.addressService.createAddress(this.form)
      : this.addressService.updateAddress(editingId, this.form);
    request.subscribe({
      next: () => {
        this.saving.set(false);
        this.cancelEdit();
        this.reload();
      },
      error: error => {
        this.saving.set(false);
        this.errorMessage.set(error.error?.message ?? 'Could not save this address.');
      },
    });
  }

  setDefault(id: number): void {
    this.errorMessage.set(null);
    this.addressService.setDefaultAddress(id).subscribe({
      next: () => this.reload(),
      error: error => this.errorMessage.set(error.error?.message ?? 'Could not update the default address.'),
    });
  }

  deleteAddress(id: number): void {
    this.errorMessage.set(null);
    this.addressService.deleteAddress(id).subscribe({
      next: () => {
        if (this.editingId() === id) this.cancelEdit();
        this.reload();
      },
      error: error => this.errorMessage.set(error.error?.message ?? 'Could not delete this address.'),
    });
  }

  private reload(): void {
    this.loading.set(true);
    this.addressService.getAddresses().subscribe({
      next: addresses => {
        this.addresses.set(addresses);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        this.errorMessage.set(error.error?.message ?? 'Could not load saved addresses.');
      },
    });
  }
}
