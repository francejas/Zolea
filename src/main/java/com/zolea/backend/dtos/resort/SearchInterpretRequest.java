package com.zolea.backend.dtos.resort;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** La frase de «Contanos qué buscás», en la Portada (GH-69). */
public record SearchInterpretRequest(
        @Schema(description = "Lo que busca, con sus palabras. Hasta 200 caracteres",
                example = "carpa en Mar del Plata el finde que viene, con pileta")
        @NotBlank(message = "Contanos qué buscás.")
        @Size(max = SearchInterpretRequest.MAX_TEXT, message = "La búsqueda puede tener hasta 200 caracteres.")
        String text
) {
    public static final int MAX_TEXT = 200;
}
