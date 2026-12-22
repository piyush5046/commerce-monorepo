import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { InventoryItem, InventoryPage } from '../models/product.model';
import { ProductService } from '../services/product.service';
import { AdminInventoryComponent } from './admin-inventory.component';

describe('AdminInventoryComponent', () => {
  const item: InventoryItem = {
    id: 2, productId: 1, name: 'Chair', sku: 'CHAIR-BLUE',
    size: 'M', color: 'Blue', stockQuantity: 3,
  };
  const page: InventoryPage = { items: [item], page: 0, size: 20, totalElements: 1, totalPages: 1 };

  it('displays and filters variant inventory and saves an expected stock quantity', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateStock: vi.fn(() => of({ ...item, stockQuantity: 8 })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('CHAIR-BLUE');
    expect(element.textContent).toContain('M / Blue');
    expect(element.textContent).toContain('Low stock');

    fixture.componentInstance.applyFilters(' chair ', 'low_stock', 3);
    expect(service.getInventory).toHaveBeenLastCalledWith('low_stock', 3, 'chair', 0);
    const quantity = element.querySelector<HTMLInputElement>('td input')!;
    quantity.value = '8';
    element.querySelector<HTMLButtonElement>('td button')!.click();
    expect(service.updateStock).toHaveBeenCalledWith(2, 3, 8);
    expect(service.getInventory).toHaveBeenCalledTimes(3);
    expect(fixture.componentInstance.message()).toContain('Stock updated');
  });

  it('rejects invalid quantities and requires a refresh after a conflict', async () => {
    const service = {
      getInventory: vi.fn(() => of(page)),
      updateStock: vi.fn(() => throwError(() => ({ status: 409 }))),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.update(item, -1);
    fixture.componentInstance.update(item, 1.5);
    expect(service.updateStock).not.toHaveBeenCalled();
    expect(fixture.componentInstance.error()).toContain('whole stock quantity');
    fixture.componentInstance.update(item, 4);
    expect(fixture.componentInstance.error()).toContain('Refresh');
    expect(service.getInventory).toHaveBeenCalledTimes(1);
    fixture.componentInstance.load();
    expect(service.getInventory).toHaveBeenCalledTimes(2);
  });

  it('ignores a stale response when filters change', async () => {
    const oldRequest = new Subject<InventoryPage>();
    const service = {
      getInventory: vi.fn().mockReturnValueOnce(oldRequest).mockReturnValue(of({ ...page, items: [] })),
    };
    await TestBed.configureTestingModule({
      imports: [AdminInventoryComponent],
      providers: [provideRouter([]), { provide: ProductService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminInventoryComponent);
    fixture.detectChanges();
    fixture.componentInstance.applyFilters('', 'out_of_stock', 5);
    oldRequest.next(page);
    expect(fixture.componentInstance.inventory()?.items).toEqual([]);
  });
});
