/** Las reservas, como las devuelve `/api/bookings`. Escritas a mano contra `/v3/api-docs`. */

import { UnitType } from './resort.models';

export type BookingStatus = 'PENDING' | 'CONFIRMED' | 'CANCELED';

/** Una persona que entra con la reserva, con su código QR. */
export interface GuestSummary {
  idGuest: number;
  fullName: string;
  dni: string | null;
  /** Si entró hoy. El código sirve para entrar todas las veces que haga falta durante la estadía. */
  isEntryValidated: boolean;
  /** Cuándo entró por última vez (`YYYY-MM-DDTHH:mm:ss`, hora de Buenos Aires); `null` si nunca entró. */
  lastEntryAt: string | null;
  qrToken: string;
}

export interface Booking {
  id: number;
  /** `YYYY-MM-DD`; las dos fechas cuentan: del 15 al 17 son tres días. */
  startDate: string;
  endDate: string;
  /** Con dos decimales exactos. */
  totalPrice: number;
  status: BookingStatus;
  createdAt: string;
  idClient: number | null;
  rentalUnitId: number;
  /** Cómo ve la unidad la persona: «A-01». */
  rentalUnitIdentifier: string;
  rentalUnitType: UnitType;
  guests: GuestSummary[];
  walkInName: string | null;
  walkInDni: string | null;
  resortId: number;
  resortName: string;
  resortLocation: string;
  resortCoverPhotoUrl: string | null;
  canceledAt: string | null;
  canceledBy: 'CLIENT' | 'ADMIN' | 'SYSTEM' | null;
  refundAmount: number | null;
  reviewed: boolean;
  payments: PaymentSummary[];
  /** Reserva de mostrador (GH-99): el email que se cargó; `null` si no se cargó o no es de mostrador. */
  walkInEmail: string | null;
  /** Cuándo se sumó a una cuenta; `null` mientras sigue sin cuenta. */
  claimedAt: string | null;
}

/**
 * La reserva de un enlace (GH-98), `GET /api/bookings/link/{code}`: la página pública que llega por
 * email. Sin DNI ni datos de la cuenta; las entradas vienen solo si está confirmada.
 */
export interface PublicBooking {
  id: number;
  status: BookingStatus;
  startDate: string;
  endDate: string;
  /** Cuántos días ocupa, contando los dos extremos. */
  days: number;
  totalPrice: number;
  rentalUnitIdentifier: string;
  rentalUnitType: UnitType;
  resortId: number;
  resortName: string;
  resortLocation: string;
  resortContactPhone: string | null;
  resortContactEmail: string | null;
  guests: PublicGuest[];
  /** Se cargó en el mostrador: se cobró ahí y los cambios se arreglan con el balneario. */
  counterBooking: boolean;
  /** Se puede sumar a una cuenta: de mostrador, con email, sin cuenta y sin cancelar. */
  claimable: boolean;
  /** Solo si `claimable`: el email y el titular, para precargar el registro. */
  claimEmail: string | null;
  claimName: string | null;
}

/** Una persona del enlace: su nombre y el contenido de su QR. */
export interface PublicGuest {
  fullName: string;
  qrToken: string;
  isEntryValidated: boolean;
  lastEntryAt: string | null;
}

/** La dirección de MercadoPago para pagar una reserva pendiente. */
export interface PaymentUrlResponse {
  paymentUrl: string;
}

/** Una persona que acompaña al titular, como se manda al reservar. El titular no va: el backend lo agrega solo. */
export interface GuestRequest {
  fullName: string;
  dni: string;
}

/** El pedido de `POST /api/bookings`. Las fechas son `YYYY-MM-DD` y las dos cuentan. */
export interface BookingRequest {
  startDate: string;
  endDate: string;
  /** El `idClient` de la sesión: si es otro, el backend responde 403. */
  clientId: number;
  rentalUnitId: number;
  guests: GuestRequest[];
}

/**
 * El pedido de `POST /api/bookings/walkin`, la reserva en mostrador: va sin `clientId` (con uno, el
 * backend responde 400) y con el nombre y el DNI de quien está en el mostrador, que no tiene cuenta.
 * El titular no va en `guests`: el backend le arma su entrada con `walkInName` y `walkInDni`.
 */
export interface WalkInBookingRequest {
  startDate: string;
  endDate: string;
  rentalUnitId: number;
  walkInName: string;
  walkInDni: string;
  /** Opcional (GH-99): recibe la confirmación y puede sumar la reserva a una cuenta. */
  walkInEmail?: string;
  guests: GuestRequest[];
}

/** Lo que devuelve la reserva en mostrador: ya confirmada, con la entrada de cada persona. */
export interface WalkInBookingResponse {
  message: string;
  booking: Booking;
}

/** Lo que devuelve crear una reserva: la reserva pendiente y adónde mandar a pagar. */
export interface BookingCheckout {
  booking: Booking;
  paymentUrl: string;
}

/** Condiciones calculadas por el servidor antes de confirmar la cancelación. */
export interface CancellationResponse {
  canCancel: boolean;
  refundAmount: number | null;
  refundPercent: number | null;
  reason: string | null;
}

/** Un cobro registrado de la reserva. */
export interface PaymentSummary {
  gatewayPaymentId: string;
  amount: number;
  status: string;
  /** Hora de Buenos Aires informada por el servidor. */
  paidAt: string | null;
}
