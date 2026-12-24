import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { AdminProductQuestion } from '../models/product-question.model';
import { ProductQuestionService } from '../services/product-question.service';

@Component({
  selector: 'app-admin-product-questions',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h2>Product questions</h2>
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (loading()) { <p>Loading product questions...</p> }
    <ul>
      @for (question of questions(); track question.id) {
        <li style="margin-bottom:20px;">
          <strong>{{ question.productName }}</strong>
          · {{ question.status }}
          · Submitted {{ question.createdAt | date:'medium' }}
          <p>{{ question.questionText }}</p>
          @if (question.status === 'PENDING') {
            <label>
              Answer
              <textarea #answer maxlength="2000" rows="4" required></textarea>
            </label>
            <button type="button" [disabled]="savingId() !== null"
              (click)="publish(question.id, answer.value)">
              {{ savingId() === question.id ? 'Publishing...' : 'Answer and publish' }}
            </button>
          } @else if (question.answerText) {
            <p><strong>Published answer:</strong> {{ question.answerText }}</p>
            <label>
              Update answer
              <textarea #answer maxlength="2000" rows="4" [value]="question.answerText"></textarea>
            </label>
            <button type="button" [disabled]="savingId() !== null"
              (click)="publish(question.id, answer.value)">Update published answer</button>
          }
          <button type="button" [disabled]="savingId() !== null" (click)="hide(question.id)">
            Hide question
          </button>
        </li>
      } @empty {
        @if (!loading()) { <li>No questions require review.</li> }
      }
    </ul>
    <button type="button" (click)="reload()" [disabled]="loading()">Refresh</button>
  `,
})
export class AdminProductQuestionsComponent implements OnInit {
  private readonly questionService = inject(ProductQuestionService);
  readonly questions = signal<AdminProductQuestion[]>([]);
  readonly loading = signal(false);
  readonly savingId = signal<number | null>(null);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.reload();
  }

  reload(): void {
    this.loading.set(true);
    this.error.set(null);
    this.questionService.getModeratableQuestions().subscribe({
      next: questions => {
        this.questions.set(questions);
        this.loading.set(false);
      },
      error: () => {
        this.error.set('Could not load product questions.');
        this.loading.set(false);
      },
    });
  }

  publish(id: number, answerText: string): void {
    if (!answerText.trim() || this.savingId() !== null) {
      if (!answerText.trim()) this.error.set('Enter an answer before publishing.');
      return;
    }
    this.save(id, 'ANSWER', answerText);
  }

  hide(id: number): void {
    if (this.savingId() !== null) return;
    this.save(id, 'HIDE');
  }

  private save(id: number, decision: 'ANSWER' | 'HIDE', answerText?: string): void {
    this.savingId.set(id);
    this.error.set(null);
    this.questionService.moderateQuestion(id, decision, answerText).subscribe({
      next: () => {
        this.savingId.set(null);
        this.reload();
      },
      error: () => {
        this.savingId.set(null);
        this.error.set(decision === 'ANSWER'
          ? 'Could not publish the answer.'
          : 'Could not hide the question.');
      },
    });
  }
}
