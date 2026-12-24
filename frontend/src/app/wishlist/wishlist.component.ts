import { DatePipe } from '@angular/common';
import { MoneyPipe } from '../services/money.pipe';
import { Component, computed, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { WishlistService } from '../services/wishlist.service';

@Component({
  selector: 'app-wishlist',
  standalone: true,
  imports: [DatePipe, MoneyPipe, RouterLink],
  template: `
    <h2>Wishlist</h2>
    @if (wishlist.pendingInvitations().length > 0) {
      <section aria-label="Registry invitations">
        <h3>Gift registry invitations</h3>
        @for (invitation of wishlist.pendingInvitations(); track invitation.id) {
          <article>
            <p>
              {{ invitation.ownerName }} invited you to co-manage
              <strong>{{ invitation.registryName }}</strong>.
            </p>
            <button
              type="button"
              [disabled]="pendingInvitationId() === invitation.id"
              (click)="acceptInvitation(invitation.id)"
            >
              Accept
            </button>
            <button
              type="button"
              [disabled]="pendingInvitationId() === invitation.id"
              (click)="declineInvitation(invitation.id)"
            >
              Decline
            </button>
          </article>
        }
      </section>
    }
    <section aria-label="Gift registries">
      <label>
        Current registry
        <select
          #registrySelect
          [value]="wishlist.selectedRegistryId() ?? ''"
          [disabled]="wishlist.loading()"
          (change)="selectRegistry(registrySelect.value)"
        >
          @for (registry of wishlist.registries(); track registry.id) {
            <option [value]="registry.id">
              {{ registry.name }}{{ registry.owner && registry.defaultRegistry ? ' (default)' : '' }}
            </option>
          }
        </select>
      </label>
      <label>
        New registry name
        <input #registryName type="text" maxlength="80" />
      </label>
      <button
        type="button"
        [disabled]="registryPending() || !registryName.value.trim()"
        (click)="createRegistry(registryName.value)"
      >
        {{ registryPending() ? 'Creating registry...' : 'Create registry' }}
      </button>
    </section>
    @if (wishlist.selectedRegistryId() !== null) {
      <section aria-label="Registry activity">
        <h3>Recent registry activity</h3>
        <button
          type="button"
          [disabled]="wishlist.activityLoading()"
          (click)="wishlist.loadActivity()"
        >
          {{ wishlist.activityLoading() ? 'Refreshing activity...' : 'Refresh activity' }}
        </button>
        @if (wishlist.activityError()) {
          <p role="alert">{{ wishlist.activityError() }}</p>
        } @else if (wishlist.activityLoading()) {
          <p>Loading recent activity...</p>
        } @else {
          <ol>
            @for (entry of wishlist.activity(); track entry.id) {
              <li>
                <strong>{{ entry.actorName }}</strong>
                {{ entry.summary }}
                <time [attr.datetime]="entry.occurredAt">
                  {{ entry.occurredAt | date: 'medium' }}
                </time>
              </li>
            } @empty {
              <li>No registry activity yet.</li>
            }
          </ol>
        }
      </section>
    }
    @if (wishlist.errorMessage()) {
      <p role="alert" style="color:#b91c1c;">{{ wishlist.errorMessage() }}</p>
    }
    @if (wishlist.loading()) {
      <p>Loading wishlist...</p>
    } @else {
      @if (wishlist.items().length > 0) {
        <section aria-label="Gift registry progress">
          <h3>Gift registry progress</h3>
          <progress
            [value]="registryProgress().purchased"
            [max]="registryProgress().desired"
            aria-label="Purchased gift progress"
          ></progress>
          <p>
            Purchased {{ registryProgress().purchased }} of {{ registryProgress().desired }} desired
            gifts; {{ registryProgress().reserved }} reserved and
            {{ registryProgress().unPurchased }} not yet purchased.
          </p>
          @if (registryProgress().complete) {
            <p role="status">Complete — all desired gifts have been purchased.</p>
          }
        </section>
        <section aria-label="Gift thank-you tracking">
          <h3>Thank-you tracking</h3>
          <p>
            {{ thankYouProgress().thanked }} of {{ thankYouProgress().total }} purchased gift
            {{ thankYouProgress().total === 1 ? 'purchase' : 'purchases' }} thanked.
          </p>
          <label>
            <input
              #needsThanksToggle
              type="checkbox"
              aria-label="Show gifts awaiting thanks only"
              [checked]="onlyNeedsThanks()"
              (change)="onlyNeedsThanks.set(needsThanksToggle.checked)"
            />
            Show gifts awaiting thanks only
          </label>
          @if (onlyNeedsThanks() && displayedWishlistItems().length === 0) {
            <p role="status">No purchased gifts are awaiting thanks.</p>
          }
        </section>
        <section aria-label="Gift registry progress by category">
          <h3>Progress by category</h3>
          @for (category of categoryProgress(); track category.key) {
            <article>
              <h4>{{ category.name }}</h4>
              <progress
                [value]="category.purchased"
                [max]="category.desired"
                [attr.aria-label]="'Purchased gift progress for ' + category.name"
              ></progress>
              <p>
                Purchased {{ category.purchased }} of {{ category.desired }} desired gifts;
                {{ category.reserved }} reserved and {{ category.unPurchased }} not yet purchased.
              </p>
            </article>
          }
        </section>
      }
      <table border="1" cellpadding="8">
        <thead>
          <tr>
            <th>Product</th>
            <th>Price</th>
            <th>Availability</th>
            @if (selectedRegistryOwner()) {
              <th>Back-in-stock alert</th>
              <th>Price-drop alert</th>
            }
            <th>Gift registry</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          @for (item of displayedWishlistItems(); track item.productId) {
            <tr>
              <td>{{ item.name }} ({{ item.sku }})</td>
              <td>{{ item.price | money }}</td>
              <td>
                @if (item.stockQuantity > 0) {
                  In stock ({{ item.stockQuantity }})
                } @else {
                  Out of stock
                }
              </td>
              @if (selectedRegistryOwner()) {
                <td>
                  @if (item.stockQuantity === 0) {
                    <button
                      type="button"
                      [disabled]="pendingProductId() === item.productId"
                      (click)="toggleAlert(item.productId, item.notifyWhenAvailable)"
                    >
                      {{
                        pendingProductId() === item.productId
                          ? 'Saving...'
                          : item.notifyWhenAvailable
                            ? 'Cancel alert'
                            : 'Notify me'
                      }}
                    </button>
                  } @else {
                    Not needed
                  }
                </td>
                <td>
                  <button
                    type="button"
                    [disabled]="pendingProductId() === item.productId"
                    (click)="togglePriceDropAlert(item.productId, item.notifyOnPriceDrop)"
                  >
                    {{
                      pendingProductId() === item.productId
                        ? 'Saving...'
                        : item.notifyOnPriceDrop
                          ? 'Cancel price alert'
                          : 'Notify on price drop'
                    }}
                  </button>
                  <small>Tracks the default price. Re-arming uses the current price.</small>
                </td>
              }
              <td>
                <label>
                  Gift priority
                  <select
                    #giftPriority
                    [value]="item.priority"
                    [disabled]="pendingProductId() === item.productId"
                    [attr.aria-label]="'Gift priority for ' + item.name"
                    (change)="setPriority(item.productId, giftPriority.value)"
                  >
                    <option value="HIGH">High</option>
                    <option value="NORMAL">Normal</option>
                    <option value="LOW">Low</option>
                  </select>
                </label>
                <small>Guests can see this priority on your shared registry.</small>
                <label>
                  Gift preference for guests
                  <textarea
                    #giftNote
                    maxlength="500"
                    [value]="item.giftNote ?? ''"
                    [attr.aria-label]="'Gift preference for ' + item.name"
                  ></textarea>
                </label>
                <small>Optional details like color or size appear on your shared registry.</small>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="setGiftNote(item.productId, giftNote.value)"
                >
                  {{
                    pendingProductId() === item.productId
                      ? 'Saving...'
                      : 'Save gift preference'
                  }}
                </button>
                <label>
                  Registry category
                  <input
                    #giftCategory
                    type="text"
                    maxlength="80"
                    [value]="item.giftCategory ?? ''"
                    [attr.aria-label]="'Registry category for ' + item.name"
                  />
                </label>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="setGiftCategory(item.productId, giftCategory.value)"
                >
                  {{
                    pendingProductId() === item.productId
                      ? 'Saving...'
                      : 'Save category'
                  }}
                </button>
                Reserved {{ item.giftReservedQuantity }} · Purchased {{ item.giftPurchasedQuantity }}
                of {{ item.giftDesiredQuantity }}
                @if (item.giftPurchasedElsewhereReports.length > 0) {
                  <section aria-label="Purchased-elsewhere reports">
                    <p>Offline purchase reports (reporters are anonymous):</p>
                    @for (
                      report of item.giftPurchasedElsewhereReports;
                      track report.id;
                      let index = $index
                    ) {
                      <div>
                        <span>
                          Report {{ index + 1 }}: {{ report.quantity }} gift(s)
                        </span>
                        <button
                          type="button"
                          [disabled]="pendingProductId() === item.productId"
                          [attr.aria-label]="'Remove offline purchase report ' + (index + 1) + ' for ' + item.name"
                          (click)="removePurchasedElsewhereReport(item.productId, report.id)"
                        >
                          Remove report
                        </button>
                      </div>
                    }
                  </section>
                }
                @if (item.giftThankYouEntries?.length) {
                  <section aria-label="Gift thank-you entries">
                    <h4>Purchased gifts</h4>
                    @for (entry of item.giftThankYouEntries; track entry.id; let index = $index) {
                      <article>
                        <p>
                          Purchase {{ index + 1 }}: {{ entry.quantity }} gift(s) —
                          {{ entry.thanked ? 'Thanked' : 'Awaiting thanks' }}
                        </p>
                        <label>
                          Thank-you note
                          <textarea
                            #thankYouNote
                            maxlength="500"
                            [value]="entry.note ?? ''"
                            [attr.aria-label]="'Thank-you note for ' + item.name + ', purchase ' + (index + 1)"
                          ></textarea>
                        </label>
                        <button
                          type="button"
                          [disabled]="pendingProductId() === item.productId"
                          (click)="updateGiftThankYou(
                            item.productId,
                            entry.id,
                            true,
                            thankYouNote.value
                          )"
                        >
                          {{ entry.thanked ? 'Save thank-you' : 'Mark thanked' }}
                        </button>
                        @if (entry.thanked) {
                          <button
                            type="button"
                            [disabled]="pendingProductId() === item.productId"
                            (click)="updateGiftThankYou(item.productId, entry.id, false, '')"
                          >
                            Undo thank-you
                          </button>
                        }
                      </article>
                    }
                  </section>
                }
                <label>
                  Desired gifts
                  <input
                    #desiredGiftQuantity
                    type="number"
                    min="1"
                    [value]="item.giftDesiredQuantity"
                    aria-label="Desired gift quantity"
                  />
                </label>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="setGiftQuantity(item.productId, desiredGiftQuantity.valueAsNumber)"
                >
                  Set quantity
                </button>
                @if (item.giftReserved) {
                  <button
                    type="button"
                    [disabled]="pendingProductId() === item.productId"
                    (click)="clearGiftReservation(item.productId)"
                  >
                    Clear reservation
                  </button>
                } @else {
                  Not reserved
                }
              </td>
              <td>
                <button
                  type="button"
                  [disabled]="pendingProductId() === item.productId"
                  (click)="remove(item.productId)"
                >
                  Remove
                </button>
              </td>
            </tr>
          } @empty {
            <tr>
              <td colspan="7">Your wishlist is empty. <a routerLink="/">Browse products</a></td>
            </tr>
          }
        </tbody>
      </table>
    }
    <section aria-label="Share wishlist">
      <h3>Share your wishlist</h3>
      @if (selectedRegistryOwner()) {
        <fieldset>
          <legend>Co-managers</legend>
          <p>Co-managers can edit this registry, its event details, and its sharing settings.</p>
          <label>
            Invite an existing account by email
            <input #collaboratorEmail type="email" autocomplete="email" />
          </label>
          <button
            type="button"
            [disabled]="collaboratorPending() || !collaboratorEmail.value.trim()"
            (click)="inviteCollaborator(collaboratorEmail.value)"
          >
            {{ collaboratorPending() ? 'Sending invitation...' : 'Invite co-manager' }}
          </button>
          @for (collaborator of wishlist.collaborators(); track collaborator.userId) {
            <article>
              <p>
                {{ collaborator.displayName || collaborator.email }}
                ({{ collaborator.status === 'PENDING' ? 'Invitation pending' : 'Co-manager' }})
              </p>
              <button
                type="button"
                [disabled]="pendingCollaboratorId() === collaborator.userId"
                (click)="revokeCollaborator(collaborator.userId)"
              >
                {{ collaborator.status === 'PENDING' ? 'Cancel invitation' : 'Remove co-manager' }}
              </button>
            </article>
          } @empty {
            <p>No co-managers yet.</p>
          }
        </fieldset>
      }
      <p>Anyone with the link can view the current products and prices. Your account details stay private.</p>
      <fieldset>
        <legend>Gift registry event details</legend>
        <p>These optional details appear on the shared wishlist.</p>
        <label>
          Occasion
          <input
            #registryEventName
            type="text"
            maxlength="120"
            [value]="wishlist.registryEventName() ?? ''"
          />
        </label>
        <label>
          Event date
          <input
            #registryEventDate
            type="date"
            [value]="wishlist.registryEventDate() ?? ''"
          />
        </label>
        <label>
          Note
          <textarea
            #registryEventNote
            maxlength="500"
            [value]="wishlist.registryEventNote() ?? ''"
          ></textarea>
        </label>
        <button
          type="button"
          [disabled]="eventPending()"
          (click)="saveRegistryEvent(
            registryEventName.value,
            registryEventDate.value,
            registryEventNote.value
          )"
        >
          {{ eventPending() ? 'Saving event...' : 'Save event details' }}
        </button>
      </fieldset>
      <fieldset>
        <legend>Event reminder email</legend>
        <p>Get one email reminder with the number of gifts still unpurchased.</p>
        <label>
          <input
            #remindersEnabled
            type="checkbox"
            [checked]="wishlist.registryEventReminderEnabled()"
            aria-label="Enable event reminder email"
          />
          Send me an event reminder
        </label>
        <label>
          Remind me
          <select
            #reminderDays
            aria-label="Event reminder timing"
            [value]="wishlist.registryEventReminderDaysBefore()"
          >
            <option value="1">1 day before</option>
            <option value="7">7 days before</option>
            <option value="14">14 days before</option>
          </select>
        </label>
        <button
          type="button"
          [disabled]="eventPending()"
          (click)="saveReminderSettings(remindersEnabled.checked, reminderDays.value)"
        >
          {{ eventPending() ? 'Saving reminders...' : 'Save reminder settings' }}
        </button>
      </fieldset>
      <fieldset>
        <legend>Reservation controls</legend>
        <p>
          Closing the registry prevents new gift reservations. Existing reservations can still be
          purchased or canceled.
        </p>
        <p>Registry status: {{ wishlist.registryClosed() ? 'Closed' : 'Open' }}</p>
        <button
          type="button"
          [disabled]="eventPending() || wishlist.shareStatusLoading()"
          (click)="setRegistryClosed(!wishlist.registryClosed())"
        >
          {{
            eventPending()
              ? 'Saving status...'
              : wishlist.registryClosed()
                ? 'Reopen registry'
                : 'Close registry'
          }}
        </button>
      </fieldset>
      @if (wishlist.shareError()) {
        <p role="alert">{{ wishlist.shareError() }}</p>
      }
      @if (wishlist.shareActive() && !shareUrl()) {
        <p>An active link exists, but it cannot be recovered here. Create a new link to replace it.</p>
      }
      @if (shareUrl(); as url) {
        <label>
          Share link
          <input type="url" readonly [value]="url" aria-label="Wishlist share link" />
        </label>
      }
      <button
        type="button"
        [disabled]="sharePending() || wishlist.loading() || wishlist.items().length === 0"
        (click)="createShareLink()"
      >
        {{
          sharePending()
            ? 'Creating link...'
            : wishlist.shareActive()
              ? 'Create a new link'
              : 'Create share link'
        }}
      </button>
      @if (wishlist.shareActive()) {
        <button type="button" [disabled]="sharePending()" (click)="revokeShareLink()">
          Revoke link
        </button>
      }
    </section>
  `,
})
export class WishlistComponent {
  readonly wishlist = inject(WishlistService);
  private readonly requestedRegistryId = signal<number | null>(null);
  readonly pendingProductId = signal<number | null>(null);
  readonly onlyNeedsThanks = signal(false);
  readonly sharePending = signal(false);
  readonly eventPending = signal(false);
  readonly registryPending = signal(false);
  readonly pendingInvitationId = signal<number | null>(null);
  readonly pendingCollaboratorId = signal<number | null>(null);
  readonly collaboratorPending = signal(false);
  readonly shareUrl = signal<string | null>(null);
  readonly selectedRegistryOwner = computed(() =>
    this.wishlist.registries().find(
      (registry) => registry.id === this.wishlist.selectedRegistryId(),
    )?.owner ?? false,
  );
  readonly thankYouProgress = computed(() => {
    const entries = this.wishlist.items().flatMap((item) => item.giftThankYouEntries ?? []);
    return {
      total: entries.length,
      thanked: entries.filter((entry) => entry.thanked).length,
    };
  });
  readonly displayedWishlistItems = computed(() => {
    const items = this.wishlist.items();
    if (!this.onlyNeedsThanks()) return items;
    return items.filter((item) =>
      item.giftThankYouEntries?.some((entry) => !entry.thanked),
    );
  });

  constructor() {
    const rawRegistryId = inject(ActivatedRoute).snapshot.queryParamMap.get('registryId');
    const requestedRegistryId = Number(rawRegistryId);
    if (rawRegistryId && Number.isSafeInteger(requestedRegistryId) && requestedRegistryId > 0) {
      this.requestedRegistryId.set(requestedRegistryId);
    }
    effect(() => {
      const requestedId = this.requestedRegistryId();
      if (requestedId !== null
        && this.wishlist.registries().some((registry) => registry.id === requestedId)) {
        this.wishlist.selectRegistry(requestedId);
      }
    });
    effect(() => {
      if (this.wishlist.selectedRegistryId() !== null) this.wishlist.loadActivity();
    });
  }
  readonly registryProgress = computed(() => {
    const items = this.wishlist.items();
    const desired = items.reduce((total, item) => total + item.giftDesiredQuantity, 0);
    const purchased = items.reduce((total, item) => total + item.giftPurchasedQuantity, 0);
    const reserved = items.reduce((total, item) => total + item.giftReservedQuantity, 0);
    return {
      desired,
      purchased,
      reserved,
      unPurchased: Math.max(0, desired - purchased),
      complete: desired > 0 && purchased >= desired,
    };
  });
  readonly categoryProgress = computed(() => {
    const groups = new Map<
      string,
      { key: string; name: string; desired: number; purchased: number; reserved: number }
    >();
    for (const item of this.wishlist.items()) {
      const categoryName = item.giftCategory?.trim() ?? '';
      const key = categoryName ? `category:${categoryName.toLowerCase()}` : 'uncategorized';
      const group = groups.get(key) ?? {
        key,
        name: categoryName || 'Uncategorized',
        desired: 0,
        purchased: 0,
        reserved: 0,
      };
      group.desired += item.giftDesiredQuantity;
      group.purchased += item.giftPurchasedQuantity;
      group.reserved += item.giftReservedQuantity;
      groups.set(key, group);
    }
    return [...groups.values()]
      .map((group) => ({
        ...group,
        unPurchased: Math.max(0, group.desired - group.purchased),
      }))
      .sort((first, second) => first.name.localeCompare(second.name));
  });

  toggleAlert(productId: number, currentlyEnabled: boolean): void {
    this.pendingProductId.set(productId);
    this.wishlist.setStockAlert(productId, !currentlyEnabled).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  selectRegistry(value: string): void {
    const registryId = Number(value);
    if (Number.isSafeInteger(registryId) && registryId > 0) {
      if (this.wishlist.selectedRegistryId() !== registryId) this.shareUrl.set(null);
      this.wishlist.selectRegistry(registryId);
    }
  }

  createRegistry(name: string): void {
    this.registryPending.set(true);
    this.wishlist.createRegistry(name.trim()).subscribe({
      next: () => this.registryPending.set(false),
      error: () => this.registryPending.set(false),
    });
  }

  acceptInvitation(invitationId: number): void {
    this.pendingInvitationId.set(invitationId);
    this.wishlist.acceptInvitation(invitationId).subscribe({
      next: () => this.pendingInvitationId.set(null),
      error: () => this.pendingInvitationId.set(null),
    });
  }

  declineInvitation(invitationId: number): void {
    this.pendingInvitationId.set(invitationId);
    this.wishlist.declineInvitation(invitationId).subscribe({
      next: () => this.pendingInvitationId.set(null),
      error: () => this.pendingInvitationId.set(null),
    });
  }

  inviteCollaborator(email: string): void {
    this.collaboratorPending.set(true);
    this.wishlist.inviteCollaborator(email.trim()).subscribe({
      next: () => this.collaboratorPending.set(false),
      error: () => this.collaboratorPending.set(false),
    });
  }

  revokeCollaborator(userId: number): void {
    this.pendingCollaboratorId.set(userId);
    this.wishlist.revokeCollaborator(userId).subscribe({
      next: () => this.pendingCollaboratorId.set(null),
      error: () => this.pendingCollaboratorId.set(null),
    });
  }

  togglePriceDropAlert(productId: number, currentlyEnabled: boolean): void {
    this.pendingProductId.set(productId);
    this.wishlist.setPriceDropAlert(productId, !currentlyEnabled).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  remove(productId: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.removeProduct(productId).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  createShareLink(): void {
    this.sharePending.set(true);
    this.wishlist.createShareLink().subscribe({
      next: ({ token }) => {
        this.shareUrl.set(
          `${window.location.origin}/wishlist/shared/${encodeURIComponent(token)}`,
        );
        this.sharePending.set(false);
        this.wishlist.loadActivity();
      },
      error: () => this.sharePending.set(false),
    });
  }

  revokeShareLink(): void {
    this.sharePending.set(true);
    this.wishlist.revokeShareLink().subscribe({
      next: () => {
        this.shareUrl.set(null);
        this.sharePending.set(false);
        this.wishlist.loadActivity();
      },
      error: () => this.sharePending.set(false),
    });
  }

  clearGiftReservation(productId: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.clearGiftReservation(productId).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  removePurchasedElsewhereReport(productId: number, reportId: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.removePurchasedElsewhereReport(productId, reportId).subscribe({
      next: () => this.pendingProductId.set(null),
      error: () => this.pendingProductId.set(null),
    });
  }

  updateGiftThankYou(
    productId: number,
    purchaseId: number,
    thanked: boolean,
    note: string,
  ): void {
    this.pendingProductId.set(productId);
    this.wishlist.updateGiftThankYou(
      productId,
      purchaseId,
      thanked,
      thanked ? note : null,
    ).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  setGiftQuantity(productId: number, desiredQuantity: number): void {
    this.pendingProductId.set(productId);
    this.wishlist.setGiftQuantity(productId, desiredQuantity).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  setPriority(productId: number, value: string): void {
    if (value !== 'HIGH' && value !== 'NORMAL' && value !== 'LOW') return;
    this.pendingProductId.set(productId);
    this.wishlist.setPriority(productId, value).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  setGiftNote(productId: number, giftNote: string): void {
    this.pendingProductId.set(productId);
    this.wishlist.setGiftNote(productId, giftNote).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  setGiftCategory(productId: number, giftCategory: string): void {
    this.pendingProductId.set(productId);
    this.wishlist.setGiftCategory(productId, giftCategory).subscribe({
      next: () => {
        this.pendingProductId.set(null);
        this.wishlist.loadActivity();
      },
      error: () => this.pendingProductId.set(null),
    });
  }

  saveRegistryEvent(eventName: string, eventDate: string, eventNote: string): void {
    this.eventPending.set(true);
    this.wishlist.updateRegistryEvent(eventName, eventDate, eventNote).subscribe({
      next: () => {
        this.eventPending.set(false);
        this.wishlist.loadActivity();
      },
      error: () => this.eventPending.set(false),
    });
  }

  saveReminderSettings(enabled: boolean, daysBefore: string): void {
    this.eventPending.set(true);
    this.wishlist.updateRegistryReminderSettings(enabled, Number(daysBefore)).subscribe({
      next: () => {
        this.eventPending.set(false);
        this.wishlist.loadActivity();
      },
      error: () => this.eventPending.set(false),
    });
  }

  setRegistryClosed(closed: boolean): void {
    this.eventPending.set(true);
    this.wishlist.setRegistryClosed(closed).subscribe({
      next: () => {
        this.eventPending.set(false);
        this.wishlist.loadActivity();
      },
      error: () => this.eventPending.set(false),
    });
  }
}
