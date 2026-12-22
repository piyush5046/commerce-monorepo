import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { AdminNotification, AdminNotificationService, NotificationPage } from '../services/admin-notification.service';
import { AdminNotificationsComponent } from './admin-notifications.component';

describe('AdminNotificationsComponent', () => {
  const failed: AdminNotification = {
    id: 8, recipientEmail: 'customer@example.com', subject: 'Order update', status: 'FAILED',
    attempts: 5, retryGeneration: 2, createdAt: '2026-01-02T03:04:05Z',
    nextAttemptAt: null, sentAt: null, lastError: 'MailSendException',
  };
  const page: NotificationPage = { items: [failed], page: 0, size: 20, totalElements: 1, totalPages: 1 };

  it('filters notifications and confirms duplicate risk before retrying once', async () => {
    const request = new Subject<void>();
    const service = { list: vi.fn(() => of(page)), retry: vi.fn(() => request) };
    await TestBed.configureTestingModule({
      imports: [AdminNotificationsComponent], providers: [{ provide: AdminNotificationService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminNotificationsComponent);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('customer@example.com');
    expect(element.textContent).toContain('MailSendException');
    fixture.componentInstance.apply('FAILED', '2026-01-01', '2026-01-31');
    expect(service.list).toHaveBeenLastCalledWith(
      { status: 'FAILED', from: '2026-01-01', to: '2026-01-31' }, 0,
    );
    fixture.componentInstance.retry(failed);
    expect(service.retry).not.toHaveBeenCalled();
    fixture.detectChanges();
    const button = Array.from(element.querySelectorAll('button'))
      .find(value => value.textContent?.includes('Retry failed email'))!;
    button.click();
    fixture.detectChanges();
    expect(element.textContent).toContain('can send a duplicate email');
    const confirm = Array.from(element.querySelectorAll('button'))
      .find(value => value.textContent?.includes('Confirm retry'))!;
    confirm.click();
    fixture.detectChanges();
    expect(service.retry).toHaveBeenCalledWith(8, 2);
    expect(confirm.disabled).toBe(true);
    fixture.componentInstance.retry(failed);
    expect(service.retry).toHaveBeenCalledTimes(1);
    request.next();
    request.complete();
    fixture.detectChanges();
    expect(element.textContent).toContain('Notification queued for retry');
    expect(service.list).toHaveBeenLastCalledWith(
      { status: 'FAILED', from: '2026-01-01', to: '2026-01-31' }, 0,
    );
  });

  it('requires a refresh after retry errors and rejects invalid date ranges', async () => {
    const service = { list: vi.fn(() => of(page)), retry: vi.fn(() => throwError(() => ({ status: 409 }))) };
    await TestBed.configureTestingModule({
      imports: [AdminNotificationsComponent], providers: [{ provide: AdminNotificationService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminNotificationsComponent);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    component.apply('FAILED', '2026-02-01', '2026-01-01');
    expect(component.error()).toContain('valid UTC date range');
    expect(service.list).toHaveBeenCalledTimes(1);
    component.confirming.set(failed);
    component.retry(failed);
    expect(component.error()).toContain('Refresh before retrying');
    component.confirming.set(failed);
    component.retry(failed);
    expect(service.retry).toHaveBeenCalledTimes(1);
    component.load();
    component.confirming.set(failed);
    component.retry(failed);
    expect(service.retry).toHaveBeenCalledTimes(2);
  });

  it('ignores stale requests and surfaces loading failures', async () => {
    const old = new Subject<NotificationPage>();
    const service = { list: vi.fn().mockReturnValueOnce(old)
      .mockReturnValueOnce(throwError(() => new Error('network'))).mockReturnValue(of(page)), retry: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [AdminNotificationsComponent], providers: [{ provide: AdminNotificationService, useValue: service }],
    }).compileComponents();
    const fixture = TestBed.createComponent(AdminNotificationsComponent);
    fixture.detectChanges();
    fixture.componentInstance.apply('SENT', '', '');
    old.next(page);
    fixture.detectChanges();
    expect(fixture.componentInstance.result()).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Could not load notifications');
    fixture.componentInstance.load();
    expect(fixture.componentInstance.result()).toEqual(page);
  });
});
