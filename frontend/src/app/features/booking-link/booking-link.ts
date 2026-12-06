import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideCalendarDays,
  LucideMail,
  LucideMapPin,
  LucidePhone,
  LucideTent,
  LucideUmbrella,
} from '@lucide/angular';
import { PublicBooking } from '../../core/api/booking.models';
import { BookingsApi } from '../../core/api/bookings.api';
import { toUserMessage } from '../../core/errors/error-message';
import { GuestQr } from '../../shared/guest-qr/guest-qr';
import { ZAlert } from '../../shared/z-alert/z-alert';
import { ZDirections } from '../../shared/z-directions/z-directions';
import { ZProblem } from '../../shared/z-problem/z-problem';
import { ZSkeleton } from '../../shared/z-skeleton/z-skeleton';
import {
  BOOKING_STATUS,
  bookingNumber,
  dayRange,
  money,
  unitLabel,
} from '../bookings/booking-format';
import { ErrorPage } from '../error-page/error-page';

type LoadState = 'loading' | 'ready' | 'not-found' | 'error';

/**
 * El enlace de la reserva (`/booking-link/:code`, GH-98): la reserva y la entrada con QR de cada
 * persona, sin iniciar sesión, para no depender de la contraseña en la puerta del balneario. Llega
 * en los emails de la reserva.
 *
 * Las entradas van una debajo de la otra, sin paso de una a otra: en la puerta se muestran todas
 * seguidas. Cancelar o calificar sí piden iniciar sesión: el botón lleva a la reserva dentro de la
 * cuenta, y si no hay sesión, el guard manda al ingreso y vuelve ahí.
 */
@Component({
  selector: 'app-booking-link',
  imports: [
    RouterLink,
    LucideCalendarDays,
    LucideMail,
    LucideMapPin,
    LucidePhone,
    LucideTent,
    LucideUmbrella,
    ErrorPage,
    GuestQr,
    ZAlert,
    ZDirections,
    ZProblem,
    ZSkeleton,
  ],
  templateUrl: './booking-link.html',
  styleUrl: './booking-link.scss',
})
export class BookingLink {
  private bookingsApi = inject(BookingsApi);

  /** El `:code` de la ruta. */
  code = input.required<string>();

  protected state = signal<LoadState>('loading');
  protected booking = signal<PublicBooking | null>(null);
  protected loadError = signal('');

  protected status = computed(() => {
    const booking = this.booking();
    return booking ? BOOKING_STATUS[booking.status] : null;
  });
  protected unit = computed(() => {
    const booking = this.booking();
    return booking ? unitLabel(booking.rentalUnitType, booking.rentalUnitIdentifier) : '';
  });
  protected days = computed(() => {
    const booking = this.booking();
    if (!booking) return '';
    return `${dayRange(booking.startDate, booking.endDate)} · ${booking.days} ${booking.days === 1 ? 'día' : 'días'}`;
  });
  protected total = computed(() => money(this.booking()?.totalPrice ?? 0));
  protected number = computed(() => bookingNumber(this.booking()?.id ?? 0));

  constructor() {
    effect(() => {
      const code = this.code();
      untracked(() => this.load(code));
    });
  }

  protected reload(): void {
    this.load(this.code());
  }

  /** El teléfono para un enlace `tel:`: solo el + y los números. */
  protected telHref(phone: string): string {
    return phone.replace(/[^0-9+]/g, '');
  }

  private load(code: string): void {
    this.state.set('loading');
    this.bookingsApi.byLink(code).subscribe({
      next: (booking) => {
        this.booking.set(booking);
        this.state.set('ready');
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 404) {
          this.state.set('not-found');
          return;
        }
        this.loadError.set(toUserMessage(error));
        this.state.set('error');
      },
    });
  }
}
