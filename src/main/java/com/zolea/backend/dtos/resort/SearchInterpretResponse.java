package com.zolea.backend.dtos.resort;

import com.zolea.backend.models.UnitType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Los filtros de {@code GET /api/resorts} que salieron de una frase (GH-69), ya revisados: lo que
 * no servía viene en null (o fuera de la lista) y no hace falta volver a mirarlo.
 */
public record SearchInterpretResponse(
        @Schema(description = "El balneario o la ciudad. Null si la frase no nombra ninguno", example = "Mar del Plata")
        String q,
        @Schema(description = "El primer día, desde hoy. Vienen las dos fechas o ninguna", example = "2026-12-05")
        LocalDate from,
        @Schema(description = "El último día, incluido. Vienen las dos fechas o ninguna", example = "2026-12-06")
        LocalDate to,
        @Schema(description = "El tipo de unidad. Null si no lo pidió o le sirven los dos", example = "TENT")
        UnitType type,
        @Schema(description = "El precio diario máximo, en pesos enteros. Null si no lo dijo", example = "30000")
        BigDecimal maxPrice,
        @Schema(description = "Los servicios pedidos, solo los que existen en el catálogo. Vacía si no pidió ninguno",
                example = "[1]")
        List<Long> amenityIds,
        @Schema(description = "El promedio mínimo de las reseñas, de 1 a 5, con un decimal. Null si no lo pidió",
                example = "4.0")
        BigDecimal minRating
) {
}
