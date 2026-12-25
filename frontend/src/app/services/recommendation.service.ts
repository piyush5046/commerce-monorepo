import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Product } from '../models/product.model';

export interface Recommendations {
  source: 'PERSONALIZED' | 'TOGETHER' | 'POPULAR';
  products: Product[];
}

@Injectable({ providedIn: 'root' })
export class RecommendationService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/recommendations`;

  personalized(): Observable<Recommendations> {
    return this.http.get<Recommendations>(this.url);
  }

  together(productIds: number[]): Observable<Recommendations> {
    let params = new HttpParams();
    for (const id of productIds) params = params.append('productId', id);
    return this.http.get<Recommendations>(`${this.url}/together`, { params });
  }
}
