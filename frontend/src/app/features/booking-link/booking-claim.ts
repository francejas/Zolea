import { HttpErrorResponse } from '@angular/common/http';
import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { BookingsApi } from '../../core/api/bookings.api';
import { toUserMessage } from '../../core/errors/error-message';
import { SessionService } from '../../core/session/session.service';
import { ZAlert } from '../../shared/z-alert/z-alert';
import { ZBtn } from '../../shared/z-btn/z-btn';
import { ZSkeleton } from '../../shared/z-skeleton/z-skeleton';
import { ErrorPage } from '../error-page/error-page';

type ClaimState = 'working' | 'not-found' | 'refused';

/**
 * «Ya tengo cuenta» (`/booking-link/:code/claim`, GH-99): suma a la cuenta de la sesión la reserva de
 * mostrador del enlace. La ruta pide sesión de cliente, así que sin sesión el guard manda a ingresar
 * y vuelve acá. Si el email de la sesión es el de la reserva, la suma y lleva a la reserva dentro de
 * la cuenta; si no, no la suma y dice por qué (con otro email, cancelada, ya en otra cuenta).
 */
@Component({
  selector: 'app-booking-claim',
  imports: [RouterLink, ErrorPage, ZAlert, ZBtn, ZSkeleton],
  templateUrl: './booking-claim.html',
  styleUrl: './booking-claim.scss',
})
export class BookingClaim {
  private readonly bookingsApi = inject(BookingsApi);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);

  /** El `:code` de la ruta. */
  readonly code = input.required<string>();

  protected readonly state = signal<ClaimState>('working');
  protected readonly message = signal('');

  constructor() {
    effect(() => {
      const code = this.code();
      untracked(() => this.claim(code));
    });
  }

  /** Sale de esta cuenta y vuelve a pedir ingreso, para entrar con el email de la reserva. */
  protected useAnotherAccount(): void {
    const back = this.router.url;
    this.session.logout();
    void this.router.navigate(['/login'], { queryParams: { volver: back } });
  }

  private claim(code: string): void {
    this.state.set('working');
    this.bookingsApi.claim(code).subscribe({
      next: (booking) => void this.router.navigate(['/bookings', booking.id], { replaceUrl: true }),
      error: (error: HttpErrorResponse) => {
        if (error.status === 404) {
          this.state.set('not-found');
          return;
        }
        this.message.set(toUserMessage(error));
        this.state.set('refused');
      },
    });
  }
}
