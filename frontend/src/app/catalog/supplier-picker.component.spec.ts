import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { SupplierPage } from '../models/supplier.model';
import { SupplierService } from '../services/supplier.service';
import { SupplierPickerComponent } from './supplier-picker.component';

describe('SupplierPickerComponent', () => {
  it('searches and pages active suppliers, with retry on failure', async () => {
    const directory = {
      list: vi.fn(() => of<SupplierPage>({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 })),
    };
    await TestBed.configureTestingModule({
      imports: [SupplierPickerComponent],
      providers: [{ provide: SupplierService, useValue: directory }],
    }).compileComponents();
    const fixture = TestBed.createComponent(SupplierPickerComponent);
    fixture.componentInstance.open();
    expect(directory.list).toHaveBeenLastCalledWith('', 0, 'active');
    directory.list.mockReturnValueOnce(throwError(() => ({ status: 500 })));
    fixture.componentInstance.search('  Acme  ');
    expect(fixture.componentInstance.loadFailed()).toBe(true);
    fixture.componentInstance.load();
    expect(directory.list).toHaveBeenLastCalledWith('Acme', 0, 'active');
    expect(fixture.componentInstance.loadFailed()).toBe(false);
    const supplier = { id: 8, name: 'Acme', contactName: null, email: null, phone: null, active: true, revision: 0 };
    directory.list.mockReturnValueOnce(of({ items: [supplier], page: 1, size: 20, totalElements: 21, totalPages: 2 }));
    fixture.componentInstance.changePage(1);
    expect(directory.list).toHaveBeenLastCalledWith('Acme', 1, 'active');
    const selected = vi.fn();
    fixture.componentInstance.selectedChange.subscribe(selected);
    fixture.componentInstance.choose(supplier);
    expect(selected).toHaveBeenCalledWith(supplier);
    expect(fixture.componentInstance.visible()).toBe(false);
  });
});
