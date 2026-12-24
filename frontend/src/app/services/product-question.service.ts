import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import {
  AdminProductQuestion,
  ProductQuestion,
  ProductQuestionDecision,
  ProductQuestionSubmission,
} from '../models/product-question.model';

@Injectable({ providedIn: 'root' })
export class ProductQuestionService {
  private readonly http = inject(HttpClient);
  private readonly productsUrl = `${environment.apiBaseUrl}/products`;
  private readonly questionsUrl = `${environment.apiBaseUrl}/questions`;

  getProductQuestions(productId: number): Observable<ProductQuestion[]> {
    return this.http.get<ProductQuestion[]>(`${this.productsUrl}/${productId}/questions`);
  }

  submitQuestion(productId: number, questionText: string): Observable<ProductQuestionSubmission> {
    return this.http.post<ProductQuestionSubmission>(
      `${this.productsUrl}/${productId}/questions`,
      { questionText },
    );
  }

  getModeratableQuestions(): Observable<AdminProductQuestion[]> {
    return this.http.get<AdminProductQuestion[]>(`${this.questionsUrl}/moderation`);
  }

  moderateQuestion(
    questionId: number,
    decision: ProductQuestionDecision,
    answerText?: string,
  ): Observable<AdminProductQuestion> {
    return this.http.patch<AdminProductQuestion>(`${this.questionsUrl}/${questionId}`, {
      decision,
      ...(answerText === undefined ? {} : { answerText }),
    });
  }
}
