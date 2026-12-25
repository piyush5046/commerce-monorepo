import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { Supplier, SupplierInput, SupplierPage } from '../models/supplier.model';
import { SupplierService } from '../services/supplier.service';

@Component({
  selector: 'app-admin-suppliers',
  standalone: true,
  imports: [RouterLink],
  template: `
    <h2>Supplier directory</h2>
    <p><a routerLink="/admin/purchase-orders">Back to purchase orders</a></p>
    <p>Supplier details are internal. Orders retain the supplier name recorded when they were created.</p>
    @if (message()) { <p role="status">{{ message() }}</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    <form (submit)="$event.preventDefault(); search(searchText.value)">
      <label>Search supplier names <input #searchText type="search" maxlength="100" [value]="query()" /></label>
      <button type="submit">Search</button>
    </form>
    <button type="button" (click)="setFilter('active')" [attr.aria-pressed]="filter() === 'active'">Active suppliers</button>
    <button type="button" (click)="setFilter('all')" [attr.aria-pressed]="filter() === 'all'">All suppliers</button>
    @if (loading()) {
      <p>Loading suppliers...</p>
    } @else if (loadFailed()) {
      <p role="alert">Could not load suppliers. <button type="button" (click)="load()">Retry</button></p>
    } @else if (suppliers(); as page) {
      <table border="1" cellpadding="6">
        <thead><tr><th>ID</th><th>Supplier</th><th>Contact</th><th>Email</th><th>Phone</th><th>Status</th><th></th></tr></thead>
        <tbody>
          @for (supplier of page.items; track supplier.id) {
            <tr><td>{{ supplier.id }}</td><td>{{ supplier.name }}</td><td>{{ supplier.contactName ?? '—' }}</td>
              <td>{{ supplier.email ?? '—' }}</td><td>{{ supplier.phone ?? '—' }}</td>
              <td>{{ supplier.active ? 'Active' : 'Archived' }}</td>
              <td><button type="button" (click)="edit(supplier)" [attr.aria-label]="'Edit supplier #' + supplier.id"
                [disabled]="saving()">Edit</button></td></tr>
          } @empty { <tr><td colspan="7">No matching suppliers.</td></tr> }
        </tbody>
      </table>
      <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
      <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0">Previous suppliers</button>
      <button type="button" (click)="changePage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next suppliers</button>
      <button type="button" (click)="load()">Refresh suppliers</button>
    }

    @if (detailLoading()) { <p>Loading supplier...</p> }
    @if (detailFailedId(); as failedId) {
      <p role="alert">Could not load supplier #{{ failedId }}.
        <button type="button" (click)="loadSupplier(failedId)" [disabled]="saving()">Retry</button>
      </p>
    }
    <h3>{{ editing() ? 'Edit supplier #' + editing()!.id : 'Add supplier' }}</h3>
    <form #supplierForm (submit)="$event.preventDefault(); save(supplierForm)">
      <label>Supplier name <input #name maxlength="200" required [value]="draftName()" (input)="draftName.set(name.value)" [disabled]="saving() || detailLoading()" /></label>
      <label>Contact name <input #contact maxlength="200" [value]="draftContact()" (input)="draftContact.set(contact.value)" [disabled]="saving() || detailLoading()" /></label>
      <label>Email <input #email type="email" maxlength="254" [value]="draftEmail()" (input)="draftEmail.set(email.value)" [disabled]="saving() || detailLoading()" /></label>
      <label>Phone <input #phone maxlength="50" [value]="draftPhone()" (input)="draftPhone.set(phone.value)" [disabled]="saving() || detailLoading()" /></label>
      <button type="submit" [disabled]="saving() || detailLoading()">{{ editing() ? 'Save supplier' : 'Add supplier' }}</button>
      @if (editing(); as supplier) {
        <button type="button" (click)="setActive(supplier, !supplier.active)" [disabled]="saving() || detailLoading()">
          {{ supplier.active ? 'Archive supplier' : 'Reactivate supplier' }}
        </button>
        <button type="button" (click)="loadSupplier(supplier.id)" [disabled]="saving() || detailLoading()">Refresh supplier</button>
        <button type="button" (click)="newSupplier()" [disabled]="saving() || detailLoading()">Add another supplier</button>
      }
    </form>
  `,
})
export class AdminSuppliersComponent implements OnInit, OnDestroy {
  private readonly directory = inject(SupplierService);
  private readonly route = inject(ActivatedRoute);
  private requests = new Subscription();
  private listRequest?: Subscription;
  private detailRequest?: Subscription;
  private page = 0;
  readonly query = signal('');
  readonly filter = signal<'active' | 'all'>('active');
  readonly suppliers = signal<SupplierPage | null>(null);
  readonly editing = signal<Supplier | null>(null);
  readonly draftName = signal('');
  readonly draftContact = signal('');
  readonly draftEmail = signal('');
  readonly draftPhone = signal('');
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly detailLoading = signal(false);
  readonly detailFailedId = signal<number | null>(null);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  ngOnInit(): void {
    this.load();
    const id = this.route.snapshot.queryParamMap.get('supplierId');
    if (id && /^[1-9]\d*$/.test(id) && Number.isSafeInteger(Number(id))) {
      this.loadSupplier(Number(id));
    } else if (id) {
      this.error.set('Invalid supplier ID.');
    }
  }

  ngOnDestroy(): void {
    this.requests.unsubscribe();
    this.listRequest?.unsubscribe();
    this.detailRequest?.unsubscribe();
  }

  search(value: string): void {
    this.query.set(value.trim());
    this.page = 0;
    this.load();
  }

  setFilter(filter: 'active' | 'all'): void {
    this.filter.set(filter);
    this.page = 0;
    this.load();
  }

  changePage(page: number): void { this.page = page; this.load(); }

  load(): void {
    this.listRequest?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.listRequest = this.directory.list(this.query(), this.page, this.filter()).subscribe({
      next: page => {
        if (page.items.length === 0 && page.page > 0) {
          this.page = Math.max(0, page.totalPages - 1);
          this.load();
          return;
        }
        this.suppliers.set(page);
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.loadFailed.set(true); },
    });
  }

  edit(supplier: Supplier): void {
    if (this.saving()) return;
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(false);
    this.detailFailedId.set(null);
    this.editing.set(supplier);
    this.setDraft(supplier);
    this.error.set(null);
    this.message.set(null);
  }

  newSupplier(): void {
    if (this.saving()) return;
    this.editing.set(null);
    this.detailFailedId.set(null);
    this.error.set(null);
    this.message.set(null);
    this.setDraft(null);
  }

  loadSupplier(id: number): void {
    if (this.saving()) return;
    this.detailRequest?.unsubscribe();
    this.detailLoading.set(true);
    this.detailFailedId.set(null);
    this.detailRequest = this.directory.get(id).subscribe({
      next: supplier => { this.editing.set(supplier); this.setDraft(supplier); this.detailLoading.set(false); },
      error: () => { this.detailLoading.set(false); this.detailFailedId.set(id); },
    });
  }

  save(form: HTMLFormElement): void {
    if (this.saving() || this.detailLoading()) return;
    const input: SupplierInput = {
      name: this.draftName().trim(), contactName: this.draftContact().trim() || null,
      email: this.draftEmail().trim() || null, phone: this.draftPhone().trim() || null,
    };
    if (!input.name || input.name.length > 200 || !form.checkValidity()) {
      this.error.set('Enter a supplier name and valid contact details.');
      return;
    }
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    const current = this.editing();
    const request = current ? this.directory.update(current.id, current.revision, input) : this.directory.create(input);
    this.requests.add(request.subscribe({
      next: supplier => {
        this.saving.set(false);
        if (current) this.editing.set(supplier);
        this.setDraft(current ? supplier : null);
        this.message.set(current ? 'Supplier updated.' : 'Supplier added.');
        this.load();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'Supplier changed. Refresh the supplier before saving again.'
          : current ? 'Could not confirm the update. Refresh the supplier before trying again.'
            : 'Could not confirm the supplier was added. Check the directory before trying again.');
      },
    }));
  }

  setActive(supplier: Supplier, active: boolean): void {
    if (this.saving() || this.detailLoading()) return;
    this.error.set(null);
    this.message.set(null);
    this.saving.set(true);
    this.requests.add(this.directory.setActive(supplier.id, supplier.revision, active).subscribe({
      next: updated => {
        this.saving.set(false);
        this.editing.set(updated);
        this.message.set(active ? 'Supplier reactivated.' : 'Supplier archived.');
        this.load();
      },
      error: error => {
        this.saving.set(false);
        this.error.set(error.status === 409
          ? 'Supplier changed. Refresh the supplier before updating its status.'
          : 'Could not confirm the status change. Refresh the supplier before trying again.');
      },
    }));
  }

  private setDraft(supplier: Supplier | null): void {
    this.draftName.set(supplier?.name ?? '');
    this.draftContact.set(supplier?.contactName ?? '');
    this.draftEmail.set(supplier?.email ?? '');
    this.draftPhone.set(supplier?.phone ?? '');
  }
}
