import { ReturnRequestResponse, ReturnStatus } from './order.model';

export interface AdminReturnQueueItem {
  orderId: number;
  orderNumber: string;
  currency: string | null;
  customerName: string | null;
  customerEmail: string | null;
  returnRequest: ReturnRequestResponse;
  slaDueAt: string | null;
  slaOverdue: boolean;
}

export interface AdminReturnQueuePage {
  items: AdminReturnQueueItem[];
  counts: Partial<Record<ReturnStatus, number>>;
  overdueCount: number;
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
