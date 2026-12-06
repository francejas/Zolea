package com.zolea.backend.dtos.booking;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** El email nuevo de una reserva de mostrador (GH-99). */
public record WalkInEmailRequest(
        @Schema(description = "El email al que se manda la confirmación y con el que se puede sumar la reserva a una cuenta", example = "marta@correo.com")
        @NotBlank(message = "El email es obligatorio")
        @Email(message = "El email no tiene un formato válido")
        String email
) {
}
