import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment';
import { RecommendationService } from './recommendation.service';

describe('RecommendationService', () => {
  it('sends each cart SKU to the together endpoint', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(RecommendationService).together([4, 8]).subscribe();
    const request = http.expectOne(req => req.url === `${environment.apiBaseUrl}/recommendations/together`);
    expect(request.request.params.getAll('productId')).toEqual(['4', '8']);
    request.flush({ source: 'POPULAR', products: [] });
    http.verify();
  });
});
