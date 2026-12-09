package com.zolea.backend.dtos.booking;

import com.zolea.backend.models.Booking;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Status;
import com.zolea.backend.models.UnitType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * La reserva como la muestra su enlace (GH-98), sin iniciar sesión: la reserva y el QR de cada
 * persona. Lleva lo justo para entrar y llegar; no lleva el DNI ni nada de la cuenta del cliente.
 *
 * <p>Los QR van solo si la reserva está confirmada, como en el Detalle de la reserva: una pendiente
 * no se pagó y una cancelada ya no entra.
 */
public record PublicBookingResponse(
        @Schema(description = "El número de la reserva: sirve para ir a la reserva dentro de la cuenta", example = "47")
        Long id,
        Status status,
        LocalDate startDate,
        LocalDate endDate,
        @Schema(description = "Cuántos días ocupa, contando los dos extremos", example = "3")
        long days,
        BigDecimal totalPrice,
        String rentalUnitIdentifier,
        UnitType rentalUnitType,
        Long resortId,
        String resortName,
        String resortLocation,
        @Schema(description = "El teléfono o WhatsApp de contacto del balneario; null si no lo cargó", nullable = true)
        String resortContactPhone,
        @Schema(description = "El email de contacto del balneario; null si no lo cargó", nullable = true)
        String resortContactEmail,
        @Schema(description = "Una entrada por persona, con su QR. Vacía si la reserva no está confirmada")
        List<Guest> guests,
        @Schema(description = "Si se cargó en el mostrador: se cobró ahí, así que cancelar o cambiar algo se arregla con el balneario, y no se puede cancelar ni calificar desde el enlace")
        boolean counterBooking,
        @Schema(description = "Si se puede sumar a una cuenta desde el enlace: de mostrador, con email, sin cuenta y sin cancelar")
        boolean claimable,
        @Schema(description = "El email de la reserva, para precargar el registro; solo si se puede sumar a una cuenta, si no null", nullable = true)
        String claimEmail,
        @Schema(description = "El nombre del titular, para precargar el registro; solo si se puede sumar a una cuenta, si no null", nullable = true)
        String claimName
) {

    /** Una persona de la reserva y el contenido de su QR (el mismo que valida la entrada). */
    public record Guest(
            String fullName,
            String qrToken,
            @Schema(description = "Si entró hoy (el día de Buenos Aires)")
            boolean isEntryValidated,
            @Schema(description = "Cuándo entró por última vez, en hora de Buenos Aires; null si nunca entró", nullable = true)
            LocalDateTime lastEntryAt
    ) {
    }

    public static PublicBookingResponse of(Booking booking, LocalDate today) {
        RentalUnit unit = booking.getRentalUnit();
        Resort resort = unit.getResort();
        List<Guest> guests = booking.getStatus() == Status.CONFIRMED && booking.getGuests() != null
                ? booking.getGuests().stream()
                        .map(g -> new Guest(g.getFullName(), g.getQrToken(), g.enteredOn(today), g.getLastEntryAt()))
                        .toList()
                : List.of();
        boolean claimable = booking.isWalkIn() && booking.getStatus() != Status.CANCELED
                && booking.getWalkInEmail() != null && !booking.getWalkInEmail().isBlank();
        return new PublicBookingResponse(
                booking.getId(),
                booking.getStatus(),
                booking.getStartDate(),
                booking.getEndDate(),
                booking.occupiedDays(),
                booking.getTotalPrice(),
                unit.getIdentifier(),
                unit.getType(),
                resort.getIdResort(),
                resort.getName(),
                resort.getLocation(),
                resort.getContactPhone(),
                resort.getContactEmail(),
                guests,
                booking.madeAtCounter(),
                claimable,
                claimable ? booking.getWalkInEmail() : null,
                claimable ? booking.getWalkInName() : null);
    }
}
