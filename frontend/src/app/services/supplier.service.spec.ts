import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { SupplierService } from './supplier.service';

describe('SupplierService', () => {
  it('sends filters, contact details, and guarded updates', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(SupplierService);
    const url = `${environment.apiBaseUrl}/admin/suppliers`;
    const input = { name: 'Acme', contactName: 'Jane', email: 'jane@example.com', phone: null };
    service.list('Acme', 2, 'all').subscribe();
    const list = http.expectOne(request => request.url === url);
    expect(list.request.params.get('q')).toBe('Acme');
    expect(list.request.params.get('page')).toBe('2');
    expect(list.request.params.get('status')).toBe('all');
    list.flush({ items: [], page: 2, size: 20, totalElements: 0, totalPages: 0 });
    service.get(8).subscribe();
    http.expectOne(`${url}/8`).flush({});
    service.create(input).subscribe();
    const create = http.expectOne(url);
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(input);
    create.flush({});
    service.update(8, 2, input).subscribe();
    const update = http.expectOne(`${url}/8`);
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ ...input, expectedRevision: 2 });
    update.flush({});
    service.setActive(8, 3, false).subscribe();
    const archive = http.expectOne(`${url}/8/status`);
    expect(archive.request.body).toEqual({ expectedRevision: 3, active: false });
    archive.flush({});
    http.verify();
  });
});
