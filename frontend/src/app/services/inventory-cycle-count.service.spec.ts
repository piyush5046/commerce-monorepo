import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { InventoryCycleCountService } from './inventory-cycle-count.service';

describe('InventoryCycleCountService', () => {
  it('sends cycle count revisions and approval reason', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(InventoryCycleCountService);
    const base = `${environment.apiBaseUrl}/admin/inventory/cycle-counts`;
    service.create({ requestKey: 'key', productIds: [3] }).subscribe();
    const create = http.expectOne(base);
    expect(create.request.body).toEqual({ requestKey: 'key', productIds: [3] });
    create.flush({});
    service.start(1, 2, 0).subscribe();
    const start = http.expectOne(`${base}/1/lines/2/start`);
    expect(start.request.body).toEqual({ expectedRevision: 0 });
    start.flush({});
    service.count(1, 2, 1, 3).subscribe();
    const count = http.expectOne(`${base}/1/lines/2/count`);
    expect(count.request.body).toEqual({ expectedRevision: 1, countedStock: 3 });
    count.flush({});
    service.apply(1, 2, 2, 'Correction').subscribe();
    const apply = http.expectOne(`${base}/1/lines/2/apply`);
    expect(apply.request.body).toEqual({ expectedRevision: 2, reason: 'Correction' });
    apply.flush({});
    service.close(1).subscribe();
    const close = http.expectOne(`${base}/1/close`);
    expect(close.request.body).toEqual({ confirmed: true });
    close.flush({});
    http.verify();
  });
});
