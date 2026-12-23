import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export type NotificationStatus = 'PENDING' | 'PROCESSING' | 'SENT' | 'FAILED' | 'CANCELLED';

export interface AdminNotification {
  id: number;
  recipientEmail: string;
  subject: string;
  status: NotificationStatus;
  attempts: number;
  retryGeneration: number;
  createdAt: string;
  nextAttemptAt: string | null;
  sentAt: string | null;
  lastError: string | null;
}

export interface NotificationPage {
  items: AdminNotification[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface NotificationFilters {
  status: NotificationStatus | '';
  from: string;
  to: string;
}

@Injectable({ providedIn: 'root' })
export class AdminNotificationService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/admin/notifications`;

  list(filters: NotificationFilters, page: number): Observable<NotificationPage> {
    return this.http.get<NotificationPage>(this.url, { params: { ...filters, page, size: 20 } });
  }

  retry(id: number, retryGeneration: number): Observable<void> {
    return this.http.post<void>(`${this.url}/${id}/retry`, { retryGeneration, confirmed: true });
  }
}
