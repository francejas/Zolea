package com.zolea.backend.services;

/**
 * A la reserva le toca un email (GH-98). Se publica dentro de la transacción que cambia la reserva y
 * el email sale recién cuando esa transacción se confirma: si se revierte, no sale.
 *
 * @param bookingId la reserva.
 * @param kind      cuál de los emails.
 */
public record BookingEmailEvent(Long bookingId, Kind kind) {

    /** Los cuatro emails de la reserva. */
    public enum Kind {
        /** Pasó a confirmada: lleva los QR. */
        CONFIRMED,
        /** La canceló el cliente o el balneario, con el reintegro calculado. */
        CANCELED,
        /** El día anterior al inicio, a las 18 h de Buenos Aires. */
        REMINDER,
        /** La limpieza la canceló porque no se pagó a tiempo. */
        EXPIRED
    }
}
