import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { email, form, FormField, required, submit, validate } from '@angular/forms/signals';
import { RouterLink } from '@angular/router';
import { LucideArrowLeft } from '@lucide/angular';
import { firstValueFrom, Subject, Subscription, takeUntil } from 'rxjs';
import { todayIso } from '../../../../shared/utils/days';

import {
  bookingDate,
  bookingTableDate,
  CANCELED_BY,
  entryStatus,
  manualRefund,
  paymentLabel,
  paymentModifier,
  stayPhase,
} from './booking-detail-format';
import { ZAlert } from '../../../../shared/z-alert/z-alert';
import { ZBtn } from '../../../../shared/z-btn/z-btn';
import { ZEmpty } from '../../../../shared/z-empty/z-empty';
import { ZProblem } from '../../../../shared/z-problem/z-problem';
import { ZSkeleton } from '../../../../shared/z-skeleton/z-skeleton';
import { ErrorPage } from '../../../error-page/error-page';
import { BookingsApi } from '../../../../core/api/bookings.api';
import { Booking, CancellationResponse } from '../../../../core/api/booking.models';
import { GuestEntry } from '../../../../core/api/entry.models';
import { byGuest, ENTRY_METHOD, entryMoment } from '../../../entry/entry-format';
import {
  BOOKING_STATUS,
  bookingNumber,
  dayCount,
  money,
  unitLabel,
} from '../../../bookings/booking-format';
import { bookingHolder } from '../booking-filters';
import { toFieldErrors, toUserMessage } from '../../../../core/errors/error-message';
import { ZField } from '../../../../shared/z-field/z-field';

@Component({
  selector: 'app-admin-booking-detail',
  imports: [
    FormField,
    RouterLink,
    LucideArrowLeft,
    ErrorPage,
    ZAlert,
    ZBtn,
    ZEmpty,
    ZField,
    ZProblem,
    ZSkeleton,
  ],
  templateUrl: './booking-detail.html',
  styleUrl: './booking-detail.scss',
})
export class AdminBookingDetail {
  private readonly api = inject(BookingsApi);
  private readonly destroyRef = inject(DestroyRef);

  private readonly cancelDialog = viewChild<ElementRef<HTMLDialogElement>>('cancelDialog');

  private readonly emailDialog = viewChild<ElementRef<HTMLDialogElement>>('emailDialog');

  private readonly reload = signal(0);
  private readonly changed = new Subject<void>();

  readonly id = input.required<string>();

  protected readonly state = signal<'loading' | 'ready' | 'forbidden' | 'not-found' | 'error'>(
    'loading',
  );

  protected readonly booking = signal<Booking | null>(null);

  /** Los ingresos de la reserva (GH-76); null mientras cargan o si fallaron. */
  protected readonly entries = signal<GuestEntry[] | null>(null);
  protected readonly entriesError = signal('');
  /** Los ingresos de cada persona, con la que entró último primero. */
  protected readonly entryGroups = computed(() => byGuest(this.entries() ?? []));
  protected readonly entryMethod = ENTRY_METHOD;
  protected readonly moment = entryMoment;
  protected readonly todayIso = todayIso;
  private entriesRequest: Subscription | null = null;
  protected readonly loadError = signal('');
  protected readonly actionError = signal('');
  protected readonly notice = signal('');

  protected readonly checking = signal(false);
  protected readonly canceling = signal(false);
  protected readonly dialogOpen = signal(false);
  protected readonly terms = signal<CancellationResponse | null>(null);

  /** El email de una reserva de mostrador (GH-99): el formulario de «Cambiar email». */
  protected readonly emailForm = form(signal({ email: '' }), (path) => {
    required(path.email, { message: 'Escribí el email.' });
    validate(path.email, ({ value }) =>
      value() !== value().trim()
        ? { kind: 'trim', message: 'Sin espacios al principio ni al final.' }
        : undefined,
    );
    email(path.email, { message: 'Escribí un email válido.' });
  });
  protected readonly emailError = signal('');
  protected readonly resending = signal(false);

  protected readonly refund = computed(() => (this.booking() ? manualRefund(this.booking()!) : 0));

  /** El contador de ingresos solo se muestra con la reserva confirmada y la estadía en curso. */
  protected readonly stay = computed(() => {
    const booking = this.booking();
    if (!booking || booking.status !== 'CONFIRMED') return null;
    return stayPhase(booking);
  });

  /** Cuántas personas entraron hoy. */
  protected readonly entered = computed(
    () => this.booking()?.guests.filter((guest) => guest.isEntryValidated).length ?? 0,
  );

  protected readonly statuses = BOOKING_STATUS;
  protected readonly number = bookingNumber;
  protected readonly money = money;
  protected readonly date = bookingDate;
  protected readonly tableDate = bookingTableDate;
  protected readonly days = dayCount;
  protected readonly unitLabel = unitLabel;
  protected readonly holder = bookingHolder;
  protected readonly paymentLabel = paymentLabel;
  protected readonly paymentModifier = paymentModifier;
  protected readonly entryStatus = entryStatus;
  protected readonly canceledBy = CANCELED_BY;

  constructor() {
    effect((onCleanup) => {
      const id = this.id();
      this.reload();

      untracked(() => {
        // Al cambiar de reserva, se descartan las operaciones anteriores.
        this.changed.next();
        this.cancelDialog()?.nativeElement.close();

        this.dialogOpen.set(false);
        this.checking.set(false);
        this.canceling.set(false);
        this.terms.set(null);
        this.booking.set(null);
        this.notice.set('');
        this.actionError.set('');
        this.state.set('loading');

        const request = this.api.get(id).subscribe({
          next: (booking) => {
            this.booking.set(booking);
            this.state.set('ready');
            this.loadEntries(booking);
          },
          error: (error: HttpErrorResponse) => {
            this.loadError.set(toUserMessage(error));

            this.state.set(
              error.status === 403 ? 'forbidden' : error.status === 404 ? 'not-found' : 'error',
            );
          },
        });

        onCleanup(() => {
          request.unsubscribe();
          this.entriesRequest?.unsubscribe();
        });
      });
    });
  }

  /**
   * Los ingresos de cada persona. En una pendiente no se piden: todavía no se puede entrar, y la
   * tarjeta lo dice.
   */
  protected loadEntries(booking: Booking): void {
    this.entriesRequest?.unsubscribe();
    this.entries.set(null);
    this.entriesError.set('');
    if (booking.status === 'PENDING') return;

    this.entriesRequest = this.api.entries(booking.id).subscribe({
      next: (entries) => this.entries.set(entries),
      error: (error: HttpErrorResponse) => this.entriesError.set(toUserMessage(error)),
    });
  }

  protected load(): void {
    if (!this.dialogOpen()) {
      this.reload.update((value) => value + 1);
    }
  }

  /** Una confirmada cuya estadía ya terminó no se cancela (`Booking.refundFor`). */
  protected stayEnded(booking: Booking): boolean {
    return booking.status === 'CONFIRMED' && booking.endDate < todayIso();
  }

  protected askCancel(): void {
    const booking = this.booking();

    if (!booking || booking.status === 'CANCELED' || this.dialogOpen() || this.stayEnded(booking)) {
      return;
    }

    this.terms.set(null);
    this.notice.set('');
    this.actionError.set('');
    this.dialogOpen.set(true);
    this.checking.set(true);

    this.cancelDialog()?.nativeElement.showModal();

    this.api
      .cancellation(booking.id)
      .pipe(takeUntil(this.changed), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (terms) => {
          this.terms.set(terms);
          this.checking.set(false);
        },
        error: (error: HttpErrorResponse) => {
          this.checking.set(false);
          this.actionError.set(toUserMessage(error));
        },
      });
  }

  /** Si la reserva se cargó en el mostrador y todavía se le puede mandar o cambiar el email. */
  protected canManageEmail(booking: Booking): boolean {
    return (
      booking.walkInName !== null && booking.claimedAt === null && booking.status !== 'CANCELED'
    );
  }

  protected resendEmail(): void {
    const booking = this.booking();
    if (!booking || this.resending()) return;
    this.resending.set(true);
    this.notice.set('');
    this.actionError.set('');
    this.api
      .resendEmail(booking.id)
      .pipe(takeUntil(this.changed), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.resending.set(false);
          this.notice.set(`Mandamos otra vez la confirmación a ${booking.walkInEmail}.`);
        },
        error: (error: HttpErrorResponse) => {
          this.resending.set(false);
          this.actionError.set(toUserMessage(error));
        },
      });
  }

  protected openEmailDialog(): void {
    const booking = this.booking();
    if (!booking || this.dialogOpen()) return;
    this.emailForm().reset({ email: booking.walkInEmail ?? '' });
    this.emailError.set('');
    this.notice.set('');
    this.dialogOpen.set(true);
    this.emailDialog()?.nativeElement.showModal();
  }

  protected closeEmailDialog(): void {
    if (this.emailForm().submitting()) return;
    this.emailDialog()?.nativeElement.close();
    this.dialogOpen.set(false);
  }

  protected onEmailDialogCancel(event: Event): void {
    event.preventDefault();
    this.closeEmailDialog();
  }

  protected onEmailSubmit(event: Event): void {
    event.preventDefault();
    void this.saveEmail();
  }

  private async saveEmail(): Promise<void> {
    const booking = this.booking();
    if (!booking || this.emailForm().submitting()) return;
    this.emailError.set('');

    await submit(this.emailForm, async () => {
      try {
        const updated = await firstValueFrom(
          this.api.changeEmail(booking.id, this.emailForm().value().email),
        );
        this.booking.set(updated);
        this.emailDialog()?.nativeElement.close();
        this.dialogOpen.set(false);
        this.notice.set(`Cambiamos el email y mandamos la confirmación a ${updated.walkInEmail}.`);
        return;
      } catch (error) {
        const err = error as HttpErrorResponse;
        const fieldErrors = toFieldErrors(this.emailForm, err);
        if (fieldErrors.length > 0) return fieldErrors;
        this.emailError.set(toUserMessage(err));
        return;
      }
    });
  }

  protected closeCancel(): void {
    if (this.canceling()) return;

    this.changed.next();
    this.checking.set(false);
    this.cancelDialog()?.nativeElement.close();
    this.dialogOpen.set(false);
  }

  protected onDialogCancel(event: Event): void {
    event.preventDefault();
    this.closeCancel();
  }

  protected confirmCancel(): void {
    const booking = this.booking();

    if (
      !booking ||
      !this.dialogOpen() ||
      !this.terms()?.canCancel ||
      this.checking() ||
      this.canceling()
    ) {
      return;
    }

    this.canceling.set(true);
    this.actionError.set('');

    this.api
      .cancel(booking.id)
      .pipe(takeUntil(this.changed), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (canceled) => {
          this.booking.set(canceled);
          this.canceling.set(false);
          this.closeCancel();

          this.notice.set(`Cancelamos la reserva ${bookingNumber(canceled.id)}.`);
        },
        error: (error: HttpErrorResponse) => {
          this.canceling.set(false);
          this.actionError.set(toUserMessage(error));
        },
      });
  }
}
