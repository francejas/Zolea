import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  Booking,
  BookingCheckout,
  BookingRequest,
  CancellationResponse,
  PaymentUrlResponse,
  PublicBooking,
  WalkInBookingRequest,
  WalkInBookingResponse,
} from './booking.models';
import { GuestEntry } from './entry.models';

/** Las reservas. Lo usan el Detalle, Reservar y las reservas del balneario: cada uno suma lo suyo. */
@Injectable({
  providedIn: 'root',
})
export class BookingsApi {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/api/bookings`;

  get(id: string | number): Observable<Booking> {
    return this.http.get<Booking>(`${this.apiUrl}/${id}`);
  }

  /**
   * Cada ingreso de las personas de la reserva, del más nuevo al más viejo. Los ve el
   * administrador del balneario y el cliente dueño.
   */
  entries(id: string | number): Observable<GuestEntry[]> {
    return this.http.get<GuestEntry[]>(`${this.apiUrl}/${id}/entries`);
  }

  /**
   * La reserva de un enlace (GH-98), sin iniciar sesión. Un código que no existe responde 404.
   */
  byLink(code: string): Observable<PublicBooking> {
    return this.http.get<PublicBooking>(`${this.apiUrl}/link/${encodeURIComponent(code)}`);
  }

  /**
   * Suma a la cuenta de la sesión la reserva de mostrador de un enlace (GH-99). Solo con el email
   * de la reserva: con otro responde 400 con el aviso. Repetir con la misma cuenta no hace nada.
   */
  claim(code: string): Observable<Booking> {
    return this.http.post<Booking>(`${this.apiUrl}/link/${encodeURIComponent(code)}/claim`, null);
  }

  /** Vuelve a mandar la confirmación de una reserva de mostrador a su email (Admin). */
  resendEmail(id: number): Observable<void> {
    return this.http.post<void>(`${this.apiUrl}/${id}/resend-email`, null);
  }

  /**
   * Corrige el email de una reserva de mostrador y manda la confirmación a la dirección nueva
   * (Admin). El enlace anterior deja de servir.
   */
  changeEmail(id: number, email: string): Observable<Booking> {
    return this.http.patch<Booking>(`${this.apiUrl}/${id}/email`, { email });
  }

  /** Las reservas de un cliente. Tiene que ser el de la sesión: las de otro responden 403. */
  byClient(clientId: number): Observable<Booking[]> {
    return this.http.get<Booking[]>(`${this.apiUrl}/client/${clientId}`);
  }

  /** Crea la reserva (queda pendiente) y trae la dirección de MercadoPago para pagarla. */
  create(request: BookingRequest): Observable<BookingCheckout> {
    return this.http.post<BookingCheckout>(this.apiUrl, request);
  }

  /**
   * La reserva en mostrador, para quien llega sin cuenta. Se confirma en el acto, sin MercadoPago:
   * se cobra en el mostrador. Solo sobre unidades del balneario del administrador.
   */
  walkIn(request: WalkInBookingRequest): Observable<WalkInBookingResponse> {
    return this.http.post<WalkInBookingResponse>(`${this.apiUrl}/walkin`, request);
  }

  /** Una dirección de pago nueva para una reserva pendiente. */
  pay(id: number): Observable<PaymentUrlResponse> {
    return this.http.post<PaymentUrlResponse>(`${this.apiUrl}/${id}/pay`, null);
  }

  /** Devuelve la reserva cancelada; la unidad queda libre para esas fechas. */
  cancel(id: number): Observable<Booking> {
    return this.http.patch<Booking>(`${this.apiUrl}/${id}/cancel`, null);
  }

  /** El servidor limita el listado al balneario del administrador autenticado. */
  list(): Observable<Booking[]> {
    return this.http.get<Booking[]>(this.apiUrl);
  }

  cancellation(id: number): Observable<CancellationResponse> {
    return this.http.get<CancellationResponse>(`${this.apiUrl}/${id}/cancellation`);
  }
}
