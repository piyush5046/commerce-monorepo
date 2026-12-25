import { Component, EventEmitter, inject, Input, OnDestroy, Output, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { Supplier, SupplierPage } from '../models/supplier.model';
import { SupplierService } from '../services/supplier.service';

@Component({
  selector: 'app-supplier-picker',
  standalone: true,
  template: `
    @if (selected) {
      <p>Directory supplier: {{ selected.name }}
        <button type="button" (click)="clear()" [disabled]="disabled">Use free-text supplier</button>
      </p>
    } @else {
      <button type="button" (click)="open()" [disabled]="disabled">Choose from supplier directory</button>
    }
    @if (visible()) {
      <form (submit)="$event.preventDefault(); search(searchText.value)">
        <label>Search active suppliers <input #searchText type="search" maxlength="100" [value]="query()" /></label>
        <button type="submit">Search suppliers</button>
        <button type="button" (click)="visible.set(false)">Close supplier picker</button>
      </form>
      @if (loading()) {
        <p>Loading suppliers...</p>
      } @else if (loadFailed()) {
        <p role="alert">Could not load suppliers. <button type="button" (click)="load()">Retry</button></p>
      } @else if (suppliers(); as page) {
        @for (supplier of page.items; track supplier.id) {
          <p>{{ supplier.name }} @if (supplier.contactName) { ({{ supplier.contactName }}) }
            <button type="button" (click)="choose(supplier)" [disabled]="disabled">Select supplier #{{ supplier.id }}</button>
          </p>
        } @empty { <p>No matching active suppliers.</p> }
        <p>Page {{ page.totalPages ? page.page + 1 : 0 }} of {{ page.totalPages }}</p>
        <button type="button" (click)="changePage(page.page - 1)" [disabled]="page.page === 0">Previous suppliers</button>
        <button type="button" (click)="changePage(page.page + 1)" [disabled]="page.page + 1 >= page.totalPages">Next suppliers</button>
      }
    }
  `,
})
export class SupplierPickerComponent implements OnDestroy {
  @Input() selected: Pick<Supplier, 'id' | 'name'> | null = null;
  @Input() disabled = false;
  @Output() selectedChange = new EventEmitter<Supplier | null>();
  private readonly directory = inject(SupplierService);
  private request?: Subscription;
  private page = 0;
  readonly query = signal('');
  readonly visible = signal(false);
  readonly loading = signal(false);
  readonly loadFailed = signal(false);
  readonly suppliers = signal<SupplierPage | null>(null);

  ngOnDestroy(): void { this.request?.unsubscribe(); }

  open(): void { this.visible.set(true); this.load(); }
  search(value: string): void { this.query.set(value.trim()); this.page = 0; this.load(); }
  changePage(page: number): void { this.page = page; this.load(); }
  choose(supplier: Supplier): void { this.selectedChange.emit(supplier); this.visible.set(false); }
  clear(): void { this.selectedChange.emit(null); }

  load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.loadFailed.set(false);
    this.request = this.directory.list(this.query(), this.page, 'active').subscribe({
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
}
