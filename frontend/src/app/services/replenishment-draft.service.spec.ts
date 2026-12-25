import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { ReplenishmentDraftService } from './replenishment-draft.service';

describe('ReplenishmentDraftService', () => {
  it('sends private draft requests with expected revisions', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(ReplenishmentDraftService);
    const url = `${environment.apiBaseUrl}/admin/inventory/replenishment-drafts`;
    service.list(1).subscribe();
    const list = http.expectOne(req => req.url === url);
    expect(list.request.params.get('page')).toBe('1');
    list.flush({ items: [], page: 1, size: 20, totalElements: 0, totalPages: 0 });
    service.create(7, [{ productId: 2, quantity: null }]).subscribe();
    const create = http.expectOne(url);
    expect(create.request.body).toEqual({ supplierId: 7, lines: [{ productId: 2, quantity: null }] });
    create.flush({});
    service.get(11).subscribe();
    http.expectOne(`${url}/11`).flush({});
    service.update(11, 2, [{ productId: 2, quantity: 4 }]).subscribe();
    const update = http.expectOne(`${url}/11`);
    expect(update.request.body).toEqual({ expectedRevision: 2, lines: [{ productId: 2, quantity: 4 }] });
    update.flush({});
    service.convert(11, 3).subscribe();
    const convert = http.expectOne(`${url}/11/convert`);
    expect(convert.request.body).toEqual({ expectedRevision: 3 });
    convert.flush({});
    service.delete(11, 3).subscribe();
    const remove = http.expectOne(req => req.url === `${url}/11` && req.method === 'DELETE');
    expect(remove.request.params.get('expectedRevision')).toBe('3');
    remove.flush(null);
    http.verify();
  });
});
