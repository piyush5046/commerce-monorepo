import { of } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { AdminProductQuestion } from '../models/product-question.model';
import { ProductQuestionService } from '../services/product-question.service';
import { AdminProductQuestionsComponent } from './admin-product-questions.component';

describe('AdminProductQuestionsComponent', () => {
  it('lets admins publish an answer for a pending question', async () => {
    const question: AdminProductQuestion = {
      id: 3,
      productId: 7,
      productName: 'Desk',
      questionText: 'Does this desk include assembly instructions?',
      answerText: null,
      status: 'PENDING',
      createdAt: '2026-12-20T10:00:00Z',
      answeredAt: null,
      moderatedAt: null,
    };
    const moderateQuestion = vi.fn().mockReturnValue(of({ ...question, status: 'PUBLISHED' }));
    const questionService = {
      getModeratableQuestions: vi.fn().mockReturnValue(of([question])),
      moderateQuestion,
    };
    await TestBed.configureTestingModule({
      imports: [AdminProductQuestionsComponent],
      providers: [{ provide: ProductQuestionService, useValue: questionService }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminProductQuestionsComponent);
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    const area = element.querySelector('textarea') as HTMLTextAreaElement;
    area.value = 'Yes, assembly instructions are included.';
    const publish = Array.from(element.querySelectorAll('button'))
      .find(button => button.textContent?.includes('Answer and publish'));
    expect(publish).toBeDefined();
    publish?.click();

    expect(moderateQuestion).toHaveBeenCalledWith(
      question.id, 'ANSWER', 'Yes, assembly instructions are included.',
    );
  });
});
