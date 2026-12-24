export interface ProductQuestion {
  id: number;
  productId: number;
  questionText: string;
  answerText: string;
  askedAt: string;
  answeredAt: string;
}

export type ProductQuestionStatus = 'PENDING' | 'PUBLISHED' | 'HIDDEN';
export type ProductQuestionDecision = 'ANSWER' | 'HIDE';

export interface ProductQuestionSubmission {
  id: number;
  productId: number;
  status: ProductQuestionStatus;
  createdAt: string;
}

export interface AdminProductQuestion {
  id: number;
  productId: number;
  productName: string;
  questionText: string;
  answerText: string | null;
  status: ProductQuestionStatus;
  createdAt: string;
  answeredAt: string | null;
  moderatedAt: string | null;
}
