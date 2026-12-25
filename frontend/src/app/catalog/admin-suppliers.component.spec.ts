import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Supplier } from '../models/supplier.model';
import { SupplierService } from '../services/supplier.service';
import { AdminSuppliersComponent } from './admin-suppliers.component';

describe('AdminSuppliersComponent', () => {
  const supplier: Supplier = {
    id: 8, name: 'Acme', contactName: 'Alex', email: 'alex@example.com', phone: '555', active: true, revision: 2,
  };

  async function setup(query: Record<string, string> = {}) {
    const directory = {
      list: vi.fn(() => of({ items: [supplier], page: 0, size: 20, totalElements: 1, totalPages: 1 })),
      get: vi.fn(() => of(supplier)),
      create: vi.fn(() => of(supplier)),
      update: vi.fn(() => of({ ...supplier, name: 'Updated', revision: 3 })),
      setActive: vi.fn(() => of({ ...supplier, active: false, revision: 3 })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminSuppliersComponent],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
        { provide: SupplierService, useValue: directory },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminSuppliersComponent);
    fixture.detectChanges();
    return { fixture, directory };
  }

  function button(element: HTMLElement, label: string): HTMLButtonElement {
    return Array.from(element.querySelectorAll('button')).find(item => item.textContent?.trim() === label)!;
  }

  function input(element: HTMLElement, label: string): HTMLInputElement {
    return Array.from(element.querySelectorAll('label')).find(item => item.textContent?.includes(label))!
      .querySelector('input')!;
  }

  function type(element: HTMLInputElement, value: string): void {
    element.value = value;
    element.dispatchEvent(new Event('input'));
  }

  it('creates a supplier, trims details, and resets the form', async () => {
    const { fixture, directory } = await setup();
    const element = fixture.nativeElement as HTMLElement;
    type(input(element, 'Supplier name'), '  New supplier  ');
    type(input(element, 'Contact name'), '  Jane ');
    type(input(element, 'Email'), 'jane@example.com');
    type(input(element, 'Phone'), ' 555 ');
    fixture.detectChanges();
    input(element, 'Supplier name').form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();
    expect(directory.create).toHaveBeenCalledWith({
      name: 'New supplier', contactName: 'Jane', email: 'jane@example.com', phone: '555',
    });
    expect(input(element, 'Supplier name').value).toBe('');
    expect(element.textContent).toContain('Supplier added.');
  });

  it('reports stale edits and refreshes the form before an archive', async () => {
    const { fixture, directory } = await setup();
    const element = fixture.nativeElement as HTMLElement;
    button(element, 'Edit').click();
    fixture.detectChanges();
    type(input(element, 'Supplier name'), 'My stale change');
    directory.update.mockReturnValueOnce(throwError(() => ({ status: 409 })));
    input(element, 'Supplier name').form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();
    expect(directory.update).toHaveBeenCalledWith(8, 2, {
      name: 'My stale change', contactName: 'Alex', email: 'alex@example.com', phone: '555',
    });
    expect(element.textContent).toContain('Supplier changed');
    button(element, 'Refresh supplier').click();
    fixture.detectChanges();
    expect(input(element, 'Supplier name').value).toBe('Acme');
    button(element, 'Archive supplier').click();
    fixture.detectChanges();
    expect(directory.setActive).toHaveBeenCalledWith(8, 2, false);
    expect(element.textContent).toContain('Supplier archived.');
    expect(button(element, 'Reactivate supplier')).toBeTruthy();
  });

  it('loads linked suppliers including archived records and retries failed listing', async () => {
    const { fixture, directory } = await setup({ supplierId: '8' });
    expect(directory.get).toHaveBeenCalledWith(8);
    expect(fixture.componentInstance.editing()?.id).toBe(8);
    directory.list.mockReturnValueOnce(throwError(() => ({ status: 500 })));
    fixture.componentInstance.setFilter('all');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Could not load suppliers');
    fixture.componentInstance.load();
    expect(directory.list).toHaveBeenLastCalledWith('', 0, 'all');
    expect(fixture.componentInstance.loadFailed()).toBe(false);
  });

  it('reactivates an archived supplier using its current revision', async () => {
    const { fixture, directory } = await setup();
    fixture.componentInstance.edit({ ...supplier, active: false });
    fixture.detectChanges();
    directory.setActive.mockReturnValueOnce(of({ ...supplier, revision: 3 }));
    button(fixture.nativeElement as HTMLElement, 'Reactivate supplier').click();
    expect(directory.setActive).toHaveBeenCalledWith(8, 2, true);
    expect(fixture.componentInstance.message()).toBe('Supplier reactivated.');
  });
});
